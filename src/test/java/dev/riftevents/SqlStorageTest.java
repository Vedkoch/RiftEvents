package dev.riftevents;

import dev.riftevents.storage.PlayerStats;
import dev.riftevents.storage.SqlStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Persistent statistics and the claim audit table, against a real SQLite file. */
class SqlStorageTest {
    @TempDir
    Path dir;

    private SqlStorage storage;

    @BeforeEach
    void open() throws Exception {
        storage = SqlStorage.sqlite(new File(dir.toFile(), "test.db"));
        storage.init();
    }

    @AfterEach
    void close() {
        storage.close();
    }

    @Test
    void unknownPlayerGetsEmptyStats() throws Exception {
        PlayerStats s = storage.load(UUID.randomUUID(), "Nobody");
        assertEquals("Nobody", s.name);
        assertEquals(0, s.entered);
        assertTrue(s.completions.isEmpty());
    }

    @Test
    void statsRoundTrip() throws Exception {
        UUID id = UUID.randomUUID();
        PlayerStats s = new PlayerStats(id, "Alex");
        s.entered = 5;
        s.completed = 3;
        s.failed = 2;
        s.kills = 120;
        s.bosses = 3;
        s.objectives = 9;
        s.rewards = 17;
        s.playSeconds = 3600;
        s.completions.put("common", 2);
        s.completions.put("void", 1);
        s.collectibles.put("rift_heart", 1);
        storage.save(s);

        PlayerStats loaded = storage.load(id, "Alex");
        assertEquals(5, loaded.entered);
        assertEquals(3, loaded.completed);
        assertEquals(2, loaded.failed);
        assertEquals(120, loaded.kills);
        assertEquals(3, loaded.bosses);
        assertEquals(9, loaded.objectives);
        assertEquals(17, loaded.rewards);
        assertEquals(3600, loaded.playSeconds);
        assertEquals(2, loaded.completions.get("common"));
        assertTrue(loaded.hasCompleted("void"));
        assertFalse(loaded.hasCompleted("legendary"));
        assertEquals(1, loaded.collectibles.get("rift_heart"));
    }

    @Test
    void savingTwiceUpdatesInsteadOfDuplicating() throws Exception {
        UUID id = UUID.randomUUID();
        PlayerStats s = new PlayerStats(id, "Alex");
        s.completed = 1;
        s.completions.put("common", 1);
        storage.save(s);
        s.completed = 2;
        s.completions.put("common", 2);
        s.completions.put("ancient", 1);
        storage.save(s);

        PlayerStats loaded = storage.load(id, "Alex");
        assertEquals(2, loaded.completed);
        assertEquals(2, loaded.completions.get("common"));
        assertEquals(1, loaded.completions.get("ancient"));
        assertEquals(2, loaded.completions.size());
    }

    @Test
    void duplicateRewardClaimsAreRejectedByTheDatabase() throws Exception {
        UUID id = UUID.randomUUID();
        assertFalse(storage.hasClaim("abc123", id, "completion"));
        assertTrue(storage.recordClaim("abc123", id, "completion"));
        assertFalse(storage.recordClaim("abc123", id, "completion"));
        assertTrue(storage.hasClaim("abc123", id, "completion"));
        assertTrue(storage.recordClaim("abc123", id, "bonus"));
        assertTrue(storage.recordClaim("def456", id, "completion"));
    }

    @Test
    void dataSurvivesReopening() throws Exception {
        UUID id = UUID.randomUUID();
        PlayerStats s = new PlayerStats(id, "Alex");
        s.kills = 42;
        storage.save(s);
        storage.close();
        SqlStorage again = SqlStorage.sqlite(new File(dir.toFile(), "test.db"));
        again.init();
        assertEquals(42, again.load(id, "Alex").kills);
        again.close();
        storage = SqlStorage.sqlite(new File(dir.toFile(), "test.db"));
        storage.init();
    }
}
