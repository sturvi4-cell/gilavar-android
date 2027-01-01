package az.gilavar.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Choreographer;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.filament.Engine;
import com.google.android.filament.Filament;
import com.google.android.filament.Renderer;
import com.google.android.filament.SwapChain;
import com.google.android.filament.android.DisplayHelper;
import com.google.android.filament.android.UiHelper;
import java.util.Locale;

/** Первый экран на телефоне: примерочная, героиня и счетчик кадров. */
public final class MainActivity extends Activity implements Choreographer.FrameCallback {
    private static final String TAG = "Gilavar";
    private static final int INK = 0xFFF6ECE2, SHADE = 0x8C1B1113, GOLD = 0xFFE3BE86;

    static { Filament.init(); }

    private Engine engine;
    private Renderer renderer;
    private SwapChain swapChain;
    private UiHelper surface;
    private DisplayHelper display;
    private RoomScene room;
    private SurfaceView picture;
    private final OrbitCamera orbit = new OrbitCamera();
    private final FrameMeter meter = new FrameMeter();
    private final Renderer.FrameInfo[] info = {new Renderer.FrameInfo()};
    private Benchmark benchmark;
    private Quality quality = Quality.NORMAL;

    private FrameLayout root;
    private TextView counter, loading;
    private LinearLayout buttons, card;
    private TextView cardText;
    private boolean ready, velvet, resumed;
    /** Сколько кадров еще нарисовать, после чего замереть; -1 рисовать всегда. Нужен только эмулятору без видеокарты. */
    private int framesLeft = -1;
    private int drawnFrames;
    private long lastFrame, lastLabel, openedAt;
    private volatile String failure;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        openedAt = System.nanoTime();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        picture = new SurfaceView(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF140D0E);
        root.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildOverlay();
        setContentView(root);
        fullScreen();

        // материалы собраны под OpenGL ES, он есть на каждом телефоне
        engine = new Engine.Builder().backend(Engine.Backend.OPENGL).featureLevel(Engine.FeatureLevel.FEATURE_LEVEL_1).build();
        renderer = engine.createRenderer();
        Renderer.ClearOptions clear = new Renderer.ClearOptions();
        clear.clear = true;
        clear.setClearColor(.02, .02, .02, 1);
        renderer.setClearOptions(clear);
        room = new RoomScene(engine, new Assets(getAssets(), "room/"));
        display = new DisplayHelper(this);
        surface = new UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK);
        surface.setRenderCallback(new SurfaceEvents());
        // больше 1080 точек по короткой стороне глаз не различит, а видеочипу это стоит дорого
        int w = getResources().getDisplayMetrics().widthPixels, h = getResources().getDisplayMetrics().heightPixels;
        int side = Math.min(w, h);
        if (side > 1080) surface.setDesiredSize(w * 1080 / side, h * 1080 / side);
        surface.attachTo(picture);
        touch();

        new Thread(() -> {
            try {
                room.readAll();
            } catch (Exception | OutOfMemoryError e) {
                Log.e(TAG, "Не прочитал файлы", e);
                failure = e.toString();
            }
        }, "assets").start();
    }

    // ------------------------------------------------------------------ экран

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void fullScreen() {
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowManager.LayoutParams p = getWindow().getAttributes();
        if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(p);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private GradientDrawable pill(int fill, int stroke, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(Math.max(1, dp(.8f)), stroke);
        return d;
    }

    private TextView text(float size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return t;
    }

    private TextView button(String title, Runnable action) {
        TextView t = text(15, INK);
        t.setText(title);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), 0, dp(8), 0);
        t.setMinHeight(dp(48));
        t.setMaxLines(1);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), pill(SHADE, 0x40E3BE86, 24), null));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private LinearLayout row(View... v) {
        LinearLayout l = new LinearLayout(this);
        for (int i = 0; i < v.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) p.leftMargin = dp(8);
            l.addView(v[i], p);
        }
        return l;
    }

    private void buildOverlay() {
        counter = text(13, INK);
        counter.setPadding(dp(12), dp(7), dp(12), dp(7));
        counter.setBackground(pill(SHADE, 0, 16));
        counter.setVisibility(View.GONE);
        FrameLayout.LayoutParams c = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        c.setMargins(dp(16), dp(40), dp(16), 0);
        root.addView(counter, c);

        loading = text(16, GOLD);
        loading.setGravity(Gravity.CENTER);
        loading.setText("Открываю примерочную");
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.setMargins(dp(24), 0, dp(24), 0);
        root.addView(loading, lp);

        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.setVisibility(View.GONE);
        LinearLayout bottom = row(button("Поближе", orbit::toggleFace), button("Замер скорости", this::measure));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(8);
        buttons.addView(row(button("Другое платье", this::changeDress), button("Повернись", () -> { if (ready) room.motion.turn(); })));
        buttons.addView(bottom, bp);
        FrameLayout.LayoutParams b = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        b.setMargins(dp(16), 0, dp(16), dp(28));
        root.addView(buttons, b);

        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(16));
        card.setBackground(pill(0xF01B1113, 0x40E3BE86, 20));
        card.setVisibility(View.GONE);
        TextView title = text(20, GOLD);
        title.setText("Замер готов");
        cardText = text(14, INK);
        cardText.setLineSpacing(0, 1.3f);
        cardText.setPadding(0, dp(10), 0, dp(16));
        card.addView(title);
        card.addView(cardText);
        card.addView(row(button("Закрыть", () -> showCard(false)), button("Поделиться", this::share)));
        FrameLayout.LayoutParams k = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        k.setMargins(dp(16), 0, dp(16), dp(28));
        root.addView(card, k);
    }

    private void showCard(boolean on) {
        card.setVisibility(on ? View.VISIBLE : View.GONE);
        buttons.setVisibility(on ? View.GONE : View.VISIBLE);
    }

    private void touch() {
        GestureDetector tap = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (b.getPointerCount() == 1) orbit.drag(-dx / picture.getWidth(), -dy / picture.getHeight());
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                orbit.toggleFace();
                return true;
            }
        });
        ScaleGestureDetector pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                orbit.pinch(d.getScaleFactor());
                return true;
            }
        });
        picture.setOnTouchListener((v, e) -> {
            if (!ready) return true;
            pinch.onTouchEvent(e);
            tap.onTouchEvent(e);
            return true;
        });
    }

    private void changeDress() {
        if (!ready) return;
        velvet = !velvet;
        room.wear(velvet);
        Log.i(TAG, "платье: " + (velvet ? "бархат" : "атлас"));
        room.motion.turn();
    }

    // ------------------------------------------------------------------ замер

    private void measure() {
        if (!ready || benchmark != null) return;
        benchmark = new Benchmark();
        buttons.setVisibility(View.GONE);
        room.apply(benchmark.start(), false);
    }

    private void finishMeasure() {
        quality = benchmark.best();
        room.apply(quality, true);
        String text = benchmark.report() + "\n\n" + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
                + "\nЭкран " + picture.getHolder().getSurfaceFrame().width() + "x" + picture.getHolder().getSurfaceFrame().height()
                + ", память " + memory() + " ГБ\n" + room.triangles / 1000 + " тыс. треугольников, " + room.draws + " предметов"
                + "\nОставил уровень «" + quality.title + "»";
        for (String l : text.split("\n")) Log.i(TAG, "bench " + l);
        cardText.setText(text);
        benchmark = null;
        showCard(true);
    }

    private String memory() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        return String.format(Locale.ROOT, "%.0f", m.totalMem / 1e9);
    }

    private void share() {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, cardText.getText().toString());
        startActivity(Intent.createChooser(i, "Отправить замер"));
    }

    // ------------------------------------------------------------------ кадр

    @Override
    public void doFrame(long now) {
        if (!resumed) return;
        Choreographer.getInstance().postFrameCallback(this);
        double seconds = lastFrame == 0 ? 1 / 60.0 : Math.min(.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        long start = System.nanoTime();
        if (!ready) {
            load();
            return;
        }
        if (swapChain == null || framesLeft == 0) return;
        room.update(seconds, orbit);
        if (benchmark != null && !room.motion.turning()) room.motion.turn();
        // если видеочип не успевает, движок пропускает кадр: такой кадр в счет не идет
        boolean drawn = renderer.beginFrame(swapChain, now);
        if (drawn) {
            if (++drawnFrames == 3) curtainUp();
            room.render(renderer);
            renderer.endFrame();
            if (framesLeft > 0 && --framesLeft == 0) {
                engine.flushAndWait();
                Log.i(TAG, "still");
            }
        }
        float cpu = (System.nanoTime() - start) / 1e6f, gpu = gpuTime();
        if (drawn) meter.frame(now, cpu, gpu);
        if (benchmark != null) {
            Quality q = benchmark.frame(seconds, drawn, now, cpu, gpu);
            if (q != null) {
                if (benchmark.running()) room.apply(q, false);
                else finishMeasure();
            }
        }
        label(now);
    }

    private void load() {
        try {
            if (failure == null && room.uploadSome(12_000_000L)) {
                ready = true;
                loading.setText("Зажигаю свет");
                Log.i(TAG, String.format(Locale.ROOT, "ready %.1f s, %d triangles, %d draws", (System.nanoTime() - openedAt) / 1e9, room.triangles, room.draws));
                fromIntent(getIntent());
                return;
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "Не собрал сцену", e);
            failure = e.toString();
        }
        loading.setText(failure != null ? "Не получилось открыть примерочную\n" + failure
                : "Открываю примерочную, " + Math.round(room.progress() * 100) + "%");
    }

    /** Первые кадры видеочип готовит программы, поэтому надпись убираем только с готовой картинкой. */
    private void curtainUp() {
        loading.setVisibility(View.GONE);
        counter.setVisibility(View.VISIBLE);
        if (benchmark == null) buttons.setVisibility(View.VISIBLE);
        meter.reset();
    }

    /** Для проверки на эмуляторе: сразу открыть нужный вид. */
    private void fromIntent(Intent i) {
        if (i.getBooleanExtra("still", false)) {
            framesLeft = 6;
            quality = Quality.values()[i.getIntExtra("level", 0)];
            room.apply(quality, false);
        }
        if (i.getBooleanExtra("velvet", false)) changeDress();
        if (i.getBooleanExtra("face", false)) orbit.toggleFace();
        if (framesLeft > 0) for (int k = 0; k < 60; k++) orbit.update(.1);
        if (i.getBooleanExtra("bench", false)) measure();
    }

    private float gpuTime() {
        if (renderer.getFrameInfoHistory(info) < 1) return 0;
        long d = info[0].denoisedGpuFrameDuration;
        return d > 0 ? d / 1e6f : 0;
    }

    private void label(long now) {
        if (now - lastLabel < 500_000_000L) return;
        lastLabel = now;
        String t = String.format(Locale.ROOT, "%.0f кадров/с", meter.fps());
        if (benchmark != null) t = benchmark.title() + ", " + t;
        counter.setText(t);
        Log.d(TAG, String.format(Locale.ROOT, "fps %.1f cpu %.2f gpu %.2f", meter.fps(), meter.cpu(), meter.gpu()));
        meter.reset();
    }

    private final class SurfaceEvents implements UiHelper.RendererCallback {
        @Override public void onNativeWindowChanged(Surface s) {
            if (swapChain != null) engine.destroySwapChain(swapChain);
            swapChain = engine.createSwapChain(s);
            display.attach(renderer, picture.getDisplay());
        }

        @Override public void onDetachedFromSurface() {
            display.detach();
            if (swapChain != null) {
                engine.destroySwapChain(swapChain);
                engine.flushAndWait();
                swapChain = null;
            }
        }

        @Override public void onResized(int w, int h) { room.resize(w, h); }
    }

    // ------------------------------------------------------------------ жизнь экрана

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        lastFrame = 0;
        meter.reset();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) fullScreen();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        surface.detach();
        // уничтожение движка освобождает все, что он создал
        engine.destroy();
    }
}
