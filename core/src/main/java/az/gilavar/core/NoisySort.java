package az.gilavar.core;

import java.util.List;

/**
 * Сортировка вставками с двоичным поиском, шаг в шаг как Array.sort в V8 для списков короче 64.
 * Нужна в одном месте: там сравнение само бросает кубик, и чтобы числа совпали с веб-версией, сравнить надо те же пары в том же порядке.
 * Библиотечная сортировка так не обещает, а на длинном списке с шумом может и упасть.
 */
final class NoisySort {
    private NoisySort() {}

    interface Difference<X> { double of(X a, X b); }

    static <X> void sort(List<X> list, Difference<X> order) {
        int n = list.size();
        if (n < 2) return;
        int run = 2;
        boolean descending = order.of(list.get(1), list.get(0)) < 0;
        for (; run < n; run++) if (order.of(list.get(run), list.get(run - 1)) < 0 != descending) break;
        if (descending) for (int i = 0, j = run - 1; i < j; i++, j--) {
            X x = list.get(i);
            list.set(i, list.get(j));
            list.set(j, x);
        }
        for (int start = run; start < n; start++) {
            X pivot = list.get(start);
            int left = 0, right = start;
            while (left < right) {
                int mid = (left + right) >>> 1;
                if (order.of(pivot, list.get(mid)) < 0) right = mid;
                else left = mid + 1;
            }
            list.remove(start);
            list.add(left, pivot);
        }
    }
}
