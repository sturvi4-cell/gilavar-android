package az.gilavar.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

/** Список отметок времени без упаковки в объекты: его смотрят на каждом шаге часов. */
final class TimeList {
    private double[] items = new double[8];
    private int size;

    void add(double t) {
        if (size == items.length) items = Arrays.copyOf(items, size * 2);
        items[size++] = t;
    }

    int size() { return size; }

    /** Сколько отметок моложе span. */
    int countYounger(double now, double span) {
        int n = 0;
        for (int i = 0; i < size; i++) if (now - items[i] < span) n++;
        return n;
    }

    void dropOlder(double now, double span) {
        int n = 0;
        for (int i = 0; i < size; i++) if (now - items[i] < span) items[n++] = items[i];
        size = n;
    }

    void replaceAll(DoubleUnaryOperator f) { for (int i = 0; i < size; i++) items[i] = f.applyAsDouble(items[i]); }

    List<Object> boxed() {
        List<Object> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) out.add(items[i]);
        return out;
    }
}
