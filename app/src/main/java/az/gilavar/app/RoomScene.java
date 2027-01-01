package az.gilavar.app;

import com.google.android.filament.AgxToneMapper;
import com.google.android.filament.Box;
import com.google.android.filament.Camera;
import com.google.android.filament.ColorGrading;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndexBuffer;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;
import com.google.android.filament.Material;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.RenderTarget;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.Renderer;
import com.google.android.filament.Scene;
import com.google.android.filament.Texture;
import com.google.android.filament.TextureSampler;
import com.google.android.filament.TransformManager;
import com.google.android.filament.VertexBuffer;
import com.google.android.filament.View;
import com.google.android.filament.Viewport;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Примерочная. Что где стоит, описано в файле scene.txt: одна строка, один предмет.
 * Тот же файл рисует и мой настольный просмотрщик, поэтому картинка на телефоне и на кадрах одна и та же.
 *
 * Файлы читает фоновый поток ({@link #readAll}), а в движок они попадают в главном потоке по частям ({@link #uploadSome}).
 */
final class RoomScene {
    private static final int VERTEX_BYTES = 44;
    private static final double NEAR = .05, FAR = 30;

    private final Engine engine;
    private final Assets assets;
    final Scene scene;
    final View view;
    final Camera camera;

    private View mirrorView;
    private Camera mirrorCamera;
    private RenderTarget mirrorTarget;
    private Texture mirrorColor, mirrorDepth;
    private final double[] mirrorPoint = new double[3];
    private double[] mirrorNormal = {0, 0, 1};
    private MaterialInstance mirrorGlass;

    private final Map<String, Texture> textures = new HashMap<>();
    private final Map<String, Mesh> meshes = new HashMap<>();
    private final Map<String, Material> materials = new HashMap<>();
    private final Map<String, MaterialInstance> instances = new HashMap<>();
    private final Map<String, Integer> entities = new HashMap<>();
    private final Map<String, float[]> face = new HashMap<>();
    private final List<String[]> shapes = new ArrayList<>();
    private final List<String> onBody = new ArrayList<>(), onHead = new ArrayList<>();
    private final List<String> satin = new ArrayList<>(), velvet = new ArrayList<>();
    private final Map<String, Float> post = new HashMap<>();
    private float[] shadowTint = {1, 1, 1, 0}, lightTint = {1, 1, 1, 0};
    private IndirectLight indirectLight;
    private ColorGrading grading;
    Motion motion;

    private String[] lines;
    private final Map<String, ByteBuffer> files = new HashMap<>();
    private volatile int filesRead, filesTotal = 1;
    private int next;
    int triangles, draws;
    private int roomTriangles, satinTriangles, velvetTriangles;
    private int width = 1, height = 1;
    private Quality quality = Quality.NORMAL;

    private static final class Mesh {
        VertexBuffer vertices;
        IndexBuffer indices;
        Box box;
        int indexCount;
    }

    RoomScene(Engine engine, Assets assets) {
        this.engine = engine;
        this.assets = assets;
        scene = engine.createScene();
        view = engine.createView();
        camera = engine.createCamera(EntityManager.get().create());
        camera.setExposure(2.8f, 1 / 60f, 100f);
        view.setScene(scene);
        view.setCamera(camera);
    }

    // ------------------------------------------------------------------ загрузка

    /** Фоновый поток: только чтение, движок не трогаем. */
    void readAll() throws IOException {
        String[] all = assets.lines("scene.txt");
        List<String> names = new ArrayList<>();
        names.add("anim.bin");
        for (String l : all) {
            String[] p = l.split(" ");
            if (p[0].equals("tex") || p[0].equals("mesh") || p[0].equals("matl") || p[0].equals("vat")) {
                if (!names.contains(p[2])) names.add(p[2]);
            } else if (p[0].equals("ibl")) names.add(p[1]);
        }
        filesTotal = names.size();
        for (String l : assets.lines("face.txt")) {
            String[] p = l.trim().split(" ");
            float[] v = new float[p.length - 1];
            for (int i = 0; i < v.length; i++) v[i] = Float.parseFloat(p[i + 1]);
            face.put(p[0], v);
        }
        for (String n : names) {
            ByteBuffer b = assets.read(n);
            synchronized (files) { files.put(n, b); }
            filesRead++;
        }
        motion = new Motion(take("anim.bin"));
        lines = all;
    }

    float progress() {
        float read = (float) filesRead / filesTotal;
        return lines == null ? read * .6f : .6f + .4f * next / lines.length;
    }

    private ByteBuffer take(String name) {
        synchronized (files) {
            ByteBuffer b = files.remove(name);
            if (b == null) throw new IllegalStateException("Нет файла " + name);
            return b;
        }
    }

    /** Главный поток: отдает движку по несколько предметов за кадр. Возвращает true, когда все готово. */
    boolean uploadSome(long budgetNanos) {
        if (lines == null) return false;
        long end = System.nanoTime() + budgetNanos;
        while (next < lines.length && System.nanoTime() < end) line(lines[next++].trim());
        if (next < lines.length) return false;
        if (grading == null) finish();
        return true;
    }

    private void line(String l) {
        if (l.isEmpty() || l.charAt(0) == '#') return;
        String[] p = l.split(" ");
        switch (p[0]) {
            case "tex": textures.put(p[1], texture(take(p[2]))); break;
            case "mesh": meshes.put(p[1], mesh(take(p[2]))); break;
            case "matl": {
                ByteBuffer b = take(p[2]);
                materials.put(p[1], new Material.Builder().payload(b, b.remaining()).build(engine));
                break;
            }
            case "inst": instance(p); break;
            case "vat": shapes(p); break;
            case "draw": draw(p); break;
            case "mirror": mirror(p); break;
            case "ibl": indirect(take(p[1]), Float.parseFloat(p[2])); break;
            case "light": light(p); break;
            case "post": post(p); break;
            case "anim": case "face": break; // уже прочитаны фоновым потоком
            default: throw new IllegalStateException("Непонятная строка сцены: " + l);
        }
    }

    private static float[] vec(String s) {
        String[] p = s.split(",");
        float[] v = new float[p.length];
        for (int i = 0; i < v.length; i++) v[i] = Float.parseFloat(p[i]);
        return v;
    }

    private Texture texture(ByteBuffer b) {
        b.position(4);
        int w = b.getInt(), h = b.getInt(), block = b.getInt();
        boolean srgb = b.getInt() == 1;
        int levels = b.getInt();
        Texture.InternalFormat f = Texture.InternalFormat.valueOf((srgb ? "SRGB8_ALPHA8_ASTC_" : "RGBA_ASTC_") + block + "x" + block);
        Texture.CompressedType c = Texture.CompressedType.valueOf((srgb ? "SRGB8_ALPHA8_ASTC_" : "RGBA_ASTC_") + block + "x" + block);
        Texture t = new Texture.Builder().width(w).height(h).levels(levels).format(f).sampler(Texture.Sampler.SAMPLER_2D).build(engine);
        for (int i = 0; i < levels; i++) {
            b.position(b.position() + 8);
            int size = b.getInt();
            ByteBuffer part = part(b, size);
            t.setImage(engine, i, new Texture.PixelBufferDescriptor(part, c, size));
        }
        return t;
    }

    private static ByteBuffer part(ByteBuffer b, int size) {
        ByteBuffer d = b.duplicate();
        d.limit(b.position() + size);
        b.position(b.position() + size);
        return d.slice().order(ByteOrder.nativeOrder());
    }

    private Mesh mesh(ByteBuffer b) {
        b.position(4);
        int vertices = b.getInt(), indices = b.getInt(), indexBytes = b.getInt();
        float[] lo = {b.getFloat(), b.getFloat(), b.getFloat()}, hi = {b.getFloat(), b.getFloat(), b.getFloat()};
        Mesh m = new Mesh();
        m.indexCount = indices;
        // запас: записанное движение выходит за пределы позы покоя
        m.box = new Box((lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2,
                (hi[0] - lo[0]) / 2 + .15f, (hi[1] - lo[1]) / 2 + .15f, (hi[2] - lo[2]) / 2 + .15f);
        m.vertices = new VertexBuffer.Builder().vertexCount(vertices).bufferCount(1)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, VERTEX_BYTES)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, VERTEX_BYTES)
                .normalized(VertexBuffer.VertexAttribute.TANGENTS)
                .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 20, VERTEX_BYTES)
                .attribute(VertexBuffer.VertexAttribute.UV1, 0, VertexBuffer.AttributeType.HALF2, 28, VERTEX_BYTES)
                .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 32, VERTEX_BYTES)
                .normalized(VertexBuffer.VertexAttribute.COLOR)
                .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.HALF4, 36, VERTEX_BYTES)
                .build(engine);
        m.vertices.setBufferAt(engine, 0, part(b, vertices * VERTEX_BYTES));
        m.indices = new IndexBuffer.Builder().indexCount(indices)
                .bufferType(indexBytes == 2 ? IndexBuffer.Builder.IndexType.USHORT : IndexBuffer.Builder.IndexType.UINT).build(engine);
        m.indices.setBuffer(engine, part(b, indices * indexBytes));
        return m;
    }

    private void instance(String[] p) {
        Material m = materials.get(p[2]);
        if (m == null) throw new IllegalStateException("Нет материала " + p[2]);
        MaterialInstance i = m.createInstance();
        instances.put(p[1], i);
        for (int k = 3; k < p.length; k++) {
            int e = p[k].indexOf('=');
            String name = p[k].substring(0, e), value = p[k].substring(e + 1);
            if (value.charAt(0) == '@') {
                String t = value.substring(1);
                if (t.equals("refl")) { mirrorGlass = i; continue; }
                TextureSampler s = new TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR,
                        t.charAt(0) == 't' ? TextureSampler.WrapMode.REPEAT : TextureSampler.WrapMode.CLAMP_TO_EDGE);
                s.setAnisotropy(4);
                Texture tx = textures.get(t);
                if (tx == null) throw new IllegalStateException("Нет текстуры " + t);
                i.setParameter(name, tx, s);
                continue;
            }
            float[] v = vec(value);
            if (v.length == 1) i.setParameter(name, v[0]);
            else if (v.length == 2) i.setParameter(name, v[0], v[1]);
            else if (v.length == 3) i.setParameter(name, v[0], v[1], v[2]);
            else i.setParameter(name, v[0], v[1], v[2], v[3]);
        }
    }

    private void shapes(String[] p) {
        Texture t = textures.get(p[2]);
        if (t == null) {
            ByteBuffer b = take(p[2]);
            b.position(4);
            int w = b.getInt(), h = b.getInt(), rows = b.getInt();
            t = new Texture.Builder().width(w).height(h).levels(1).format(Texture.InternalFormat.RGBA16F).build(engine);
            t.setImage(engine, 0, new Texture.PixelBufferDescriptor(part(b, b.remaining()), Texture.Format.RGBA, Texture.Type.HALF));
            textures.put(p[2], t);
            post.put("rows " + p[2], (float) rows);
        }
        MaterialInstance i = instances.get(p[1]);
        i.setParameter("pca", t, new TextureSampler(TextureSampler.MinFilter.NEAREST, TextureSampler.MagFilter.NEAREST));
        i.setParameter("rows", post.get("rows " + p[2]));
        i.setParameter("kn", (float) motion.shapes(p[3]));
        shapes.add(new String[] {p[1], p[3]});
    }

    private void draw(String[] p) {
        Mesh m = meshes.get(p[2]);
        MaterialInstance i = instances.get(p[3]);
        if (m == null || i == null) throw new IllegalStateException("Не хватает для " + p[1]);
        boolean cast = true, receive = true;
        int channel = -1, mirrored = 1;
        for (int k = 4; k < p.length; k++) {
            int e = p[k].indexOf('=');
            if (e < 0) continue;
            String a = p[k].substring(0, e), v = p[k].substring(e + 1);
            switch (a) {
                case "cast": cast = v.equals("1"); break;
                case "recv": receive = v.equals("1"); break;
                case "ch": channel = Integer.parseInt(v); break;
                case "mir": mirrored = Integer.parseInt(v); break;
                case "rig": (v.equals("head") ? onHead : onBody).add(p[1]); break;
                default: break;
            }
        }
        int e = EntityManager.get().create();
        RenderableManager.Builder b = new RenderableManager.Builder(1).boundingBox(m.box).material(0, i)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, m.vertices, m.indices)
                .castShadows(cast).receiveShadows(receive).layerMask(0xff, mirrored == 1 ? 3 : 2);
        if (channel >= 0) b.lightChannel(0, false).lightChannel(channel, true);
        b.build(engine, e);
        TransformManager tm = engine.getTransformManager();
        if (!tm.hasComponent(e)) tm.create(e);
        entities.put(p[1], e);
        if (p[1].startsWith("dress")) {
            satin.add(p[1]);
            satinTriangles += m.indexCount / 3;
            draws++;
        } else if (p[1].startsWith("velvet")) {
            velvet.add(p[1]);
            velvetTriangles += m.indexCount / 3;
        } else {
            scene.addEntity(e);
            roomTriangles += m.indexCount / 3;
            draws++;
        }
    }

    private void light(String[] p) {
        float[] pos = {0, 0, 0}, to = null, color = {1, 1, 1}, cone = {.3f, .6f}, bias = {.001f, 1};
        float intensity = 1000, falloff = 10, bulb = .05f;
        int size = 1024, channels = 1;
        boolean shadow = false;
        for (int k = 3; k < p.length; k++) {
            int e = p[k].indexOf('=');
            String a = p[k].substring(0, e), v = p[k].substring(e + 1);
            switch (a) {
                case "pos": pos = vec(v); break;
                case "to": to = vec(v); break;
                case "col": color = vec(v); break;
                case "cone": cone = vec(v); break;
                case "bias": bias = vec(v); break;
                case "int": intensity = Float.parseFloat(v); break;
                case "fall": falloff = Float.parseFloat(v); break;
                case "bulb": bulb = Float.parseFloat(v); break;
                case "res": size = Integer.parseInt(v); break;
                case "ch": channels = Integer.parseInt(v); break;
                case "shadow": shadow = v.equals("1"); break;
                default: break;
            }
        }
        double[] d = Mat.normalize(to[0] - pos[0], to[1] - pos[1], to[2] - pos[2]);
        LightManager.ShadowOptions o = new LightManager.ShadowOptions();
        o.mapSize = size;
        o.shadowBulbRadius = bulb;
        o.constantBias = bias[0];
        o.normalBias = bias[1];
        int e = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.FOCUSED_SPOT).color(color[0], color[1], color[2]).position(pos[0], pos[1], pos[2])
                .direction((float) d[0], (float) d[1], (float) d[2]).intensity(intensity).falloff(falloff).spotLightCone(cone[0], cone[1])
                .castShadows(shadow).shadowOptions(o).lightChannel(0, (channels & 1) != 0).lightChannel(1, (channels & 2) != 0).build(engine, e);
        scene.addEntity(e);
    }

    /** Отраженный свет комнаты: кубическая карта в контейнере KTX, рядом с ней девять коэффициентов рассеянного света. */
    private void indirect(ByteBuffer b, float intensity) {
        b.position(36);
        int size = b.getInt();
        b.position(56);
        int levels = b.getInt(), keyBytes = b.getInt(), keysEnd = b.position() + keyBytes;
        float[] sh = new float[27];
        while (b.position() < keysEnd) {
            int n = b.getInt();
            byte[] kv = new byte[n];
            b.get(kv);
            b.position(b.position() + (4 - n % 4) % 4);
            int z = 0;
            while (z < n && kv[z] != 0) z++;
            if (new String(kv, 0, z).equals("sh")) {
                String[] v = new String(kv, z + 1, n - z - 1).replace('\0', ' ').trim().split("\\s+");
                for (int i = 0; i < 27; i++) sh[i] = Float.parseFloat(v[i]);
            }
        }
        b.position(keysEnd);
        Texture t = new Texture.Builder().width(size).height(size).levels(levels)
                .format(Texture.InternalFormat.R11F_G11F_B10F).sampler(Texture.Sampler.SAMPLER_CUBEMAP).build(engine);
        for (int i = 0; i < levels; i++) {
            int w = Math.max(1, size >> i);
            b.position(b.position() + 4);
            t.setImage(engine, i, 0, 0, 0, w, w, 6, new Texture.PixelBufferDescriptor(part(b, w * w * 4 * 6),
                    Texture.Format.RGB, Texture.Type.UINT_10F_11F_11F_REV));
        }
        textures.put("ibl", t);
        indirectLight = new IndirectLight.Builder().reflections(t).irradiance(3, sh).intensity(intensity).build(engine);
        scene.setIndirectLight(indirectLight);
    }

    private void post(String[] p) {
        for (int k = 1; k < p.length; k++) {
            int e = p[k].indexOf('=');
            String a = p[k].substring(0, e), v = p[k].substring(e + 1);
            if (a.equals("shadows") || a.equals("highs")) {
                float[] c = vec(v);
                float[] q = {c[0], c[1], c[2], 0};
                if (a.equals("shadows")) shadowTint = q; else lightTint = q;
            } else if (Character.isDigit(v.charAt(0)) || v.charAt(0) == '-' || v.charAt(0) == '.') post.put(a, Float.parseFloat(v));
        }
    }

    private float post(String name) {
        Float f = post.get(name);
        return f == null ? 0 : f;
    }

    private void finish() {
        grading = new ColorGrading.Builder().quality(ColorGrading.QualityLevel.HIGH).toneMapper(new AgxToneMapper(AgxToneMapper.AgxLook.PUNCHY))
                .exposure(post("exp")).whiteBalance(post("temp"), 0).contrast(post("con")).saturation(post("sat"))
                .shadowsMidtonesHighlights(shadowTint, new float[] {1, 1, 1, 0}, lightTint, new float[] {0, .333f, .55f, 1}).build(engine);
        view.setColorGrading(grading);
        view.setShadowType(View.ShadowType.PCF);
        View.VignetteOptions v = new View.VignetteOptions();
        v.enabled = true;
        v.midPoint = post("vig");
        view.setVignetteOptions(v);
        View.BloomOptions bl = new View.BloomOptions();
        bl.enabled = true;
        bl.strength = post("bloom");
        bl.threshold = true;
        view.setBloomOptions(bl);
        wear(false);
        apply(quality, true);
    }

    // ------------------------------------------------------------------ зеркало

    private void mirror(String[] p) {
        for (int i = 0; i < 3; i++) mirrorPoint[i] = Double.parseDouble(p[2 + i]);
        mirrorNormal = Mat.normalize(Double.parseDouble(p[5]), Double.parseDouble(p[6]), Double.parseDouble(p[7]));
        mirrorView = engine.createView();
        mirrorCamera = engine.createCamera(EntityManager.get().create());
        mirrorCamera.setExposure(2.8f, 1 / 60f, 100f);
        mirrorView.setScene(scene);
        mirrorView.setCamera(mirrorCamera);
        mirrorView.setPostProcessingEnabled(false);
        mirrorView.setFrontFaceWindingInverted(true);
        mirrorView.setVisibleLayers(0xff, 1);
        mirrorView.setShadowType(View.ShadowType.PCF);
        view.setVisibleLayers(0xff, 0xff);
    }

    private void resizeMirror() {
        if (mirrorView == null || mirrorGlass == null) return;
        int w = Math.max(16, Math.round(width * quality.mirror)), h = Math.max(16, Math.round(height * quality.mirror));
        if (mirrorColor != null && mirrorColor.getWidth(0) == w && mirrorColor.getHeight(0) == h) return;
        RenderTarget oldTarget = mirrorTarget;
        Texture oldColor = mirrorColor, oldDepth = mirrorDepth;
        mirrorColor = new Texture.Builder().width(w).height(h).levels(1).format(Texture.InternalFormat.RGBA16F)
                .usage(Texture.Usage.COLOR_ATTACHMENT | Texture.Usage.SAMPLEABLE).build(engine);
        mirrorDepth = new Texture.Builder().width(w).height(h).levels(1).format(Texture.InternalFormat.DEPTH24)
                .usage(Texture.Usage.DEPTH_ATTACHMENT).build(engine);
        mirrorTarget = new RenderTarget.Builder().texture(RenderTarget.AttachmentPoint.COLOR, mirrorColor)
                .texture(RenderTarget.AttachmentPoint.DEPTH, mirrorDepth).build(engine);
        mirrorView.setRenderTarget(mirrorTarget);
        mirrorView.setViewport(new Viewport(0, 0, w, h));
        mirrorGlass.setParameter("refl", mirrorColor, new TextureSampler(TextureSampler.MinFilter.LINEAR,
                TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE));
        if (oldTarget != null) {
            engine.destroyRenderTarget(oldTarget);
            engine.destroyTexture(oldColor);
            engine.destroyTexture(oldDepth);
        }
    }

    /** Камера за зеркалом: отражаем настоящую и режем все, что стоит позади стекла. */
    private void aimMirror() {
        double[] n = mirrorNormal;
        double d = n[0] * mirrorPoint[0] + n[1] * mirrorPoint[1] + n[2] * mirrorPoint[2];
        double[] s = Mat.identity();
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) s[j * 4 + i] = (i == j ? 1 : 0) - 2 * n[i] * n[j];
            s[12 + i] = 2 * d * n[i];
        }
        double[] model = Mat.mul(s, camera.getModelMatrix((double[]) null));
        mirrorCamera.setModelMatrix(model);
        double[] toView = Mat.rigidInverse(model);
        double[] point = Mat.apply(toView, mirrorPoint[0] + n[0] * .02, mirrorPoint[1] + n[1] * .02, mirrorPoint[2] + n[2] * .02, 1);
        double[] normal = Mat.apply(toView, n[0], n[1], n[2], 0);
        double[] plane = {normal[0], normal[1], normal[2], -(normal[0] * point[0] + normal[1] * point[1] + normal[2] * point[2])};
        double[] p = camera.getProjectionMatrix((double[]) null);
        double[] q = {(Math.signum(plane[0]) + p[8]) / p[0], (Math.signum(plane[1]) + p[9]) / p[5], -1, (1 + p[10]) / p[14]};
        double k = 2 / (plane[0] * q[0] + plane[1] * q[1] + plane[2] * q[2] + plane[3] * q[3]);
        p[2] = plane[0] * k;
        p[6] = plane[1] * k;
        p[10] = plane[2] * k + 1;
        p[14] = plane[3] * k;
        mirrorCamera.setCustomProjection(p, camera.getCullingProjectionMatrix(null), NEAR, FAR);
    }

    // ------------------------------------------------------------------ каждый кадр

    void resize(int w, int h) {
        width = w;
        height = h;
        view.setViewport(new Viewport(0, 0, w, h));
        resizeMirror();
    }

    /** @param adaptive разрешить движку самому менять разрешение; на время замера выключаем */
    void apply(Quality q, boolean adaptive) {
        quality = q;
        View.MultiSampleAntiAliasingOptions ms = new View.MultiSampleAntiAliasingOptions();
        ms.enabled = q.msaa;
        ms.sampleCount = 4;
        view.setMultiSampleAntiAliasingOptions(ms);
        view.setAntiAliasing(View.AntiAliasing.FXAA);
        View.AmbientOcclusionOptions ao = new View.AmbientOcclusionOptions();
        ao.enabled = q.occlusion;
        ao.radius = post("aor");
        ao.power = post("aopow");
        ao.aoType = q == Quality.FULL ? View.AmbientOcclusionOptions.AmbientOcclusionType.GTAO
                : View.AmbientOcclusionOptions.AmbientOcclusionType.SAO;
        ao.quality = q == Quality.FULL ? View.QualityLevel.HIGH : View.QualityLevel.LOW;
        ao.lowPassFilter = View.QualityLevel.MEDIUM;
        ao.upsampling = View.QualityLevel.HIGH;
        ao.resolution = .5f;
        view.setAmbientOcclusionOptions(ao);
        View.DepthOfFieldOptions dof = new View.DepthOfFieldOptions();
        dof.enabled = q.depthOfField;
        dof.cocScale = Math.max(.1f, post("dof"));
        view.setDepthOfFieldOptions(dof);
        View.DynamicResolutionOptions dr = new View.DynamicResolutionOptions();
        dr.enabled = adaptive && q.minScale < q.maxScale;
        dr.minScale = q.minScale;
        dr.maxScale = q.maxScale;
        dr.homogeneousScaling = true;
        dr.quality = View.QualityLevel.MEDIUM;
        view.setDynamicResolutionOptions(dr);
        resizeMirror();
    }

    /** Меняет платье: атласное или бархатное. */
    void wear(boolean velvetDress) {
        triangles = roomTriangles + (velvetDress ? velvetTriangles : satinTriangles);
        for (String n : satin) show(n, !velvetDress);
        for (String n : velvet) show(n, velvetDress);
    }

    private void show(String name, boolean visible) {
        int e = entities.get(name);
        scene.remove(e);
        if (visible) scene.addEntity(e);
    }

    private final float[] co = new float[Motion.MAX_SHAPES];

    void update(double seconds, OrbitCamera orbit) {
        orbit.update(seconds);
        double aspect = (double) width / height;
        // на узких экранах берем чуть шире, чтобы зеркало не уходило за край
        camera.setLensProjection(orbit.focalLength * Math.pow(Math.min(1, aspect / .5625), .6), aspect, NEAR, FAR);
        camera.setModelMatrix(Mat.lookAt(orbit.eye, orbit.at));
        camera.setFocusDistance((float) Math.sqrt(sq(orbit.eye[0]) + sq(orbit.eye[1] - 1.6) + sq(orbit.eye[2])));
        if (mirrorView != null) aimMirror();

        motion.advance(seconds);
        for (String[] s : shapes) {
            float[] w = motion.weights(s[1]);
            System.arraycopy(w, 0, co, 0, co.length);
            instances.get(s[0]).setParameter("co", MaterialInstance.FloatElement.FLOAT4, co, 0, co.length / 4);
        }
        double[] body = motion.body(), head = Mat.mul(body, motion.headLocal());
        TransformManager tm = engine.getTransformManager();
        float[] b = Mat.toFloat(body), h = Mat.toFloat(head);
        for (String n : onBody) tm.setTransform(tm.getInstance(entities.get(n)), b);
        for (String n : onHead) tm.setTransform(tm.getInstance(entities.get(n)), h);
        look(head, orbit.eye);
    }

    private static double sq(double x) { return x * x; }

    /** Взгляд идет за камерой, но глаза не поворачиваются дальше живого человека. */
    private void look(double[] head, double[] to) {
        float[] r = face.get("HR"), t = face.get("HT");
        double[] rest = Mat.identity();
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) rest[j * 4 + i] = r[i * 3 + j];
            rest[12 + i] = t[i];
        }
        double[] m = Mat.mul(head, rest);
        double[] f = Mat.normalize(m[8], m[9], m[10]);
        for (String side : new String[] {"L", "R"}) {
            float[] e = face.get("eye" + side);
            double[] c = Mat.apply(m, e[0], e[1], e[2], 1);
            double[] g = Mat.normalize(to[0] - c[0], to[1] - c[1], to[2] - c[2]);
            double angle = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, g[0] * f[0] + g[1] * f[1] + g[2] * f[2]))));
            double k = Math.min(1, 22 / Math.max(angle, 1e-3));
            g = Mat.normalize(f[0] * (1 - k) + g[0] * k, f[1] * (1 - k) + g[1] * k, f[2] * (1 - k) + g[2] * k);
            MaterialInstance i = instances.get("ey" + side);
            i.setParameter("fwd", (float) g[0], (float) g[1], (float) g[2]);
            i.setParameter("hfwd", (float) f[0], (float) f[1], (float) f[2]);
            i.setParameter("rgt", (float) m[0], (float) m[1], (float) m[2]);
            i.setParameter("hrgt", (float) m[0], (float) m[1], (float) m[2]);
        }
    }

    void render(Renderer renderer) {
        if (mirrorView != null && mirrorTarget != null) renderer.render(mirrorView);
        renderer.render(view);
    }
}
