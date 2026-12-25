package dev.riftevents;

import dev.riftevents.util.WeightedTable;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeightedTableTest {
    @Test
    void respectsWeights() {
        Map<String, Double> w = new LinkedHashMap<>();
        w.put("a", 1.0);
        w.put("b", 3.0);
        WeightedTable<String> t = WeightedTable.ofWeights(w);
        Random rnd = new Random(42);
        int b = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) if (t.roll(rnd).equals("b")) b++;
        double share = b / (double) n;
        assertTrue(share > 0.72 && share < 0.78, "expected ~0.75 but was " + share);
        assertEquals(0.75, t.chance("b"), 1e-9);
        assertEquals(0.25, t.chance("a"), 1e-9);
    }

    @Test
    void ignoresZeroNegativeAndNaNWeights() {
        Map<String, Double> w = new LinkedHashMap<>();
        w.put("zero", 0.0);
        w.put("neg", -4.0);
        w.put("nan", Double.NaN);
        w.put("ok", 2.0);
        WeightedTable<String> t = WeightedTable.ofWeights(w);
        assertEquals(1, t.size());
        Random rnd = new Random(1);
        for (int i = 0; i < 100; i++) assertEquals("ok", t.roll(rnd));
    }

    @Test
    void emptyTableReturnsNull() {
        WeightedTable<String> t = WeightedTable.ofWeights(Map.of());
        assertTrue(t.isEmpty());
        assertNull(t.roll(new Random()));
        assertEquals(0, t.chance("x"));
    }

    @Test
    void rollManyReturnsRequestedCount() {
        WeightedTable<String> t = WeightedTable.ofWeights(Map.of("a", 1.0));
        assertEquals(5, t.rollMany(5, new Random()).size());
    }
}
