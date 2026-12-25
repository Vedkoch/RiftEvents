package dev.riftevents.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import java.util.random.RandomGenerator;

/** Immutable weighted random table. Entries with a non-positive / NaN weight are ignored. */
public final class WeightedTable<T> {
    private final List<T> items = new ArrayList<>();
    private final List<Double> weights = new ArrayList<>();
    private final double[] cumulative;
    private final double total;

    public WeightedTable(Collection<? extends T> source, ToDoubleFunction<? super T> weigher) {
        double sum = 0;
        List<Double> cum = new ArrayList<>();
        for (T item : source) {
            double w = weigher.applyAsDouble(item);
            if (Double.isNaN(w) || Double.isInfinite(w) || w <= 0) continue;
            sum += w;
            items.add(item);
            weights.add(w);
            cum.add(sum);
        }
        this.total = sum;
        this.cumulative = new double[cum.size()];
        for (int i = 0; i < cum.size(); i++) cumulative[i] = cum.get(i);
    }

    public static WeightedTable<String> ofWeights(Map<String, Double> map) {
        return new WeightedTable<>(map.keySet(), map::get);
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public int size() {
        return items.size();
    }

    public double totalWeight() {
        return total;
    }

    public List<T> items() {
        return Collections.unmodifiableList(items);
    }

    /** Returns null when the table is empty. */
    public T roll(RandomGenerator rnd) {
        if (items.isEmpty()) return null;
        double r = rnd.nextDouble() * total;
        int idx = Arrays.binarySearch(cumulative, r);
        if (idx >= 0) idx++; else idx = -idx - 1;
        if (idx >= items.size()) idx = items.size() - 1;
        return items.get(idx);
    }

    public List<T> rollMany(int n, RandomGenerator rnd) {
        List<T> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            T t = roll(rnd);
            if (t != null) out.add(t);
        }
        return out;
    }

    /** Probability (0..1) of one roll returning the item. */
    public double chance(T item) {
        int i = items.indexOf(item);
        if (i < 0 || total <= 0) return 0;
        return weights.get(i) / total;
    }
}
