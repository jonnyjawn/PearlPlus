package dev.zenith.pearlplus;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class PearlPlusConfig {
    public final AutoLoadConfig autoLoad = new AutoLoadConfig();
    public final AutoDetectConfig autoDetect = new AutoDetectConfig();

    public String defaultPearlId = "Base";

    public final Map<UUID, PlayerPearls> players = new LinkedHashMap<>();
    public final Map<UUID, WhitelistedPlayer> whitelist = new LinkedHashMap<>();

    public static class AutoLoadConfig {
        public boolean enabled = true;
        public boolean allowNoiseAfterPearl = true;
        public boolean returnToStartPos = true;
        public boolean autoDefaultToPresent = true;
        public boolean whitelistEnabled = false;
        public boolean dropPearlAfterLoad = true;
        public String loadCommand = "load";

        // Persistent return-home position (set with `.pearlplus sethome`).
        // null => capture the bot's current position at load time (old behaviour).
        public HomePos home = null;

        // Anti-stuck tuning. The primary stuck signal is Baritone's own
        // accepted/failed path result; these deadlines are only backstops for
        // the pathological case where a path future never completes.
        public long pathStageTimeoutMs = 20_000;     // + ~0.5s per block of distance
        public int interactLookTicks = 5;            // ticks to settle aim before clicking
        public int interactLockTimeoutTicks = 20;    // give up aiming after ~1s

        public static final class HomePos {
            public int x;
            public int y;
            public int z;

            public HomePos() { }

            public HomePos(int x, int y, int z) {
                this.x = x;
                this.y = y;
                this.z = z;
            }
        }
    }

    public static final class AutoDetectConfig {
        public boolean enabled = true;
        public boolean temporaryMode = false;
        public boolean distanceCheck = false;
        public int temporaryRemovalRange = 32; //blocks
    }

    public static final class PlayerPearls {
        public String playerName;
        public String defaultPearlId;
        public Map<String, StoredPearl> pearls = new LinkedHashMap<>();
    }

    public static final class StoredPearl {
        public String pearlId;
        public int x;
        public int y;
        public int z;
    }

    public static final class WhitelistedPlayer {
        public String username;
        public UUID uuid;
        
        public WhitelistedPlayer(String username, UUID uuid) {
            this.username = username;
            this.uuid = uuid;
        }
    }
}
