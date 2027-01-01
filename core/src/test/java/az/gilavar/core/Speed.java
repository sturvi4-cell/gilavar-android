package az.gilavar.core;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.management.ManagementFactory;

/** Замеры: сколько стоит игровой день, один шаг часов (10 секунд игры) и сколько памяти он выделяет. */
public final class Speed {
    private static final long DAY = 86_400_000;
    private static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    public static void main(String[] args) throws IOException {
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8");
        long t = System.nanoTime();
        Content content = Content.bundled();
        out.println("контент читается за " + (System.nanoTime() - t) / 1_000_000 + " мс (холодная машина)");
        for (int i = 0; i < 2; i++) Bot.play(content, 1, 60, Bot.Options.of(i + 1)); // прогрев
        t = System.nanoTime();
        Bot.play(content, 1, 180, Bot.Options.of(7));
        out.println("180 дней вместе с ботом: " + (System.nanoTime() - t) / 1_000_000 + " мс");
        for (int days : new int[] {1, 30, 180}) {
            Game g = Bot.play(content, 1, days, Bot.Options.of(7)).game;
            measure(out, "день " + days + ", без хозяйки", g, false);
            measure(out, "день " + days + ", хозяйка на месте", g, true);
            String save = g.save();
            t = System.nanoTime();
            for (int i = 0; i < 200; i++) Game.load(content, g.save(), x -> 0);
            out.println("  сохранить и открыть: " + (System.nanoTime() - t) / 200_000 + " мкс, файл " + save.length() / 1024 + " КБ");
        }
    }

    private static void measure(PrintStream out, String name, Game from, boolean online) {
        int days = 20;
        Game g = null;
        long time = 0, bytes = 0, calls = 0, one = 0;
        for (int round = 0; round < 3; round++) {
            g = Game.load(from.content, from.save(), x -> 0);
            long start = (long) g.state.now, id = Thread.currentThread().getId(), b = THREADS.getThreadAllocatedBytes(id), t = System.nanoTime();
            for (int d = 1; d <= days; d++) g.advance(start + d * DAY, online);
            time = System.nanoTime() - t;
            bytes = THREADS.getThreadAllocatedBytes(id) - b;
            // как в приложении: вызов раз в 10 секунд
            long now = start + days * DAY;
            t = System.nanoTime();
            for (calls = 1; calls <= 8640; calls++) g.advance(now + calls * 10_000, online);
            one = System.nanoTime() - t;
        }
        long ticks = days * 8640L;
        out.println(name + ": игровой день " + time / days / 1000 + " мкс, шаг " + time / ticks + " нс и " + bytes / ticks + " байт; отдельный вызов advance раз в 10 секунд " + one / calls + " нс");
    }
}
