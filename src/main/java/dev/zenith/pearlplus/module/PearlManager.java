package dev.zenith.pearlplus.module;

import com.zenith.Proxy;
import com.zenith.discord.Embed;
import com.zenith.mc.block.BlockPos;
import com.zenith.mc.item.ItemRegistry;
import com.zenith.mc.item.ItemData;
import com.zenith.feature.inventory.actions.DropItem;
import com.zenith.feature.inventory.actions.MoveToHotbarSlot;
import com.zenith.feature.inventory.InventoryActionRequest;
import com.zenith.feature.inventory.util.InventoryUtil;
import com.zenith.util.ChatUtil;
import org.geysermc.mcprotocollib.protocol.data.game.inventory.MoveToHotbarAction;
import dev.zenith.pearlplus.PearlPlusConfig;
import com.zenith.module.api.Module;

import com.zenith.feature.pathfinder.PathingRequestFuture;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static com.zenith.Globals.*;
import static dev.zenith.pearlplus.PearlPlusPlugin.LOG;
import static dev.zenith.pearlplus.PearlPlusPlugin.PLUGIN_CONFIG;

public class PearlManager {
    private final Module notifier;

    public PearlManager(Module notifier) {
        this.notifier = notifier;
    }

    public record PlayerPearl(UUID ownerUuid, String ownerName, PearlPlusConfig.StoredPearl pearl) {
    }

    public Optional<PlayerPearl> findPearl(UUID ownerUuid, String pearlId) {
        if (ownerUuid == null || pearlId == null || pearlId.isBlank()) {
            return Optional.empty();
        }
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null) return Optional.empty();
        PearlPlusConfig.StoredPearl stored = entry.pearls.get(pearlId);
        if (stored == null) return Optional.empty();
        return Optional.of(new PlayerPearl(ownerUuid, entry.playerName, stored));
    }

    public List<PearlPlusConfig.StoredPearl> listPearls(UUID ownerUuid) {
        if (ownerUuid == null) return List.of();
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null) return List.of();
        return new ArrayList<>(entry.pearls.values());
    }

    public PearlPlusConfig.StoredPearl recordPearl(UUID ownerUuid, String ownerName, String pearlId, int x, int y, int z) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.computeIfAbsent(ownerUuid, uuid -> new PearlPlusConfig.PlayerPearls());
        entry.playerName = ownerName;
        if (entry.defaultPearlId == null || entry.defaultPearlId.isBlank()) {
            entry.defaultPearlId = pearlId;
        }
        PearlPlusConfig.StoredPearl stored = entry.pearls.computeIfAbsent(pearlId, id -> new PearlPlusConfig.StoredPearl());
        stored.pearlId = pearlId;
        stored.x = x;
        stored.y = y;
        stored.z = z;
        return stored;
    }

    public void removePearl(UUID ownerUuid, String pearlId) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null) return;
        entry.pearls.remove(pearlId);
        if (pearlId != null && pearlId.equals(entry.defaultPearlId)) {
            entry.defaultPearlId = entry.pearls.keySet().stream().findFirst().orElse(null);
        }
        if (entry.pearls.isEmpty()) {
            PLUGIN_CONFIG.players.remove(ownerUuid);
        }
    }

    public boolean renamePearl(UUID ownerUuid, String oldPearlId, String newPearlId) {
        if (ownerUuid == null || oldPearlId == null || newPearlId == null
                || oldPearlId.isBlank() || newPearlId.isBlank()) {
            return false;
        }

        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null) return false;

        PearlPlusConfig.StoredPearl existing = entry.pearls.get(oldPearlId);
        if (existing == null) return false;
        if (entry.pearls.containsKey(newPearlId)) return false;

        entry.pearls.remove(oldPearlId);
        existing.pearlId = newPearlId;
        entry.pearls.put(newPearlId, existing);

        if (oldPearlId.equals(entry.defaultPearlId)) {
            entry.defaultPearlId = newPearlId;
        }
        return true;
    }

    public String defaultPearlId(UUID ownerUuid) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null) return null;
        String configuredDefault = entry.defaultPearlId;
        if (configuredDefault != null && entry.pearls.containsKey(configuredDefault)) {
            if (!PLUGIN_CONFIG.autoLoad.autoDefaultToPresent || isPearlPresent(entry.pearls.get(configuredDefault))) {
                return configuredDefault;
            }
        }

        if (PLUGIN_CONFIG.autoLoad.autoDefaultToPresent) {
            for (Map.Entry<String, PearlPlusConfig.StoredPearl> pearlEntry : entry.pearls.entrySet()) {
                if (isPearlPresent(pearlEntry.getValue())) {
                    return pearlEntry.getKey();
                }
            }
        }

        if (configuredDefault != null && entry.pearls.containsKey(configuredDefault)) {
            return configuredDefault;
        }

        return entry.pearls.keySet().stream().findFirst().orElse(null);
    }

    public void setDefaultPearl(UUID ownerUuid, String pearlId) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null) return;
        if (pearlId != null && entry.pearls.containsKey(pearlId)) {
            entry.defaultPearlId = pearlId;
        }
    }

    public String resolvePearlId(UUID ownerUuid, String pearlId) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null || pearlId == null) return null;
        return entry.pearls.keySet().stream()
                .filter(id -> id.equalsIgnoreCase(pearlId))
                .findFirst()
                .orElse(null);
    }

    public boolean isPearlPresent(PearlPlusConfig.StoredPearl pearl) {
        if (pearl == null || CACHE == null || CACHE.getEntityCache() == null) {
            return false;
        }
        if (!isWithinPresenceRange(pearl)) {
            return false;
        }
        return CACHE.getEntityCache().getEntities().values().stream()
                .anyMatch(entity -> entity.getEntityType() == org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType.ENDER_PEARL
                        && Math.floor(entity.getX()) == pearl.x
                        && Math.floor(entity.getZ()) == pearl.z);
    }

    private boolean isWithinPresenceRange(PearlPlusConfig.StoredPearl pearl) {
        if (CACHE == null || CACHE.getPlayerCache() == null || CACHE.getPlayerCache().getThePlayer() == null) {
            return false;
        }

        var player = CACHE.getPlayerCache().getThePlayer();
        double dx = player.getX() - pearl.x;
        double dy = player.getY() - pearl.y;
        double dz = player.getZ() - pearl.z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return distance <= PLUGIN_CONFIG.autoDetect.temporaryRemovalRange;
    }

    // find the nearest trapdoor block around the stored pearl location.
    private BlockPos findNearestTrapdoorAround(final PearlPlusConfig.StoredPearl pearl, final int radius) {
        if (pearl == null || CACHE == null || CACHE.getChunkCache() == null) {
            return null;
        }

        var chunkCache = CACHE.getChunkCache();

        final int baseX = pearl.x;
        final int baseY = pearl.y;
        final int baseZ = pearl.z;

        BlockPos bestPos = null;
        int bestDistSq = Integer.MAX_VALUE;

        for (int dx = -radius; dx <= radius; dx++) {
            final int x = baseX + dx;

            for (int dy = -radius; dy <= radius; dy++) {
                final int y = baseY + dy;

                for (int dz = -radius; dz <= radius; dz++) {
                    final int z = baseZ + dz;

                    var section = chunkCache.getChunkSection(x, y, z);
                    if (section == null) {
                        continue;
                    }

                    int relX = x & 15;
                    int relY = y & 15;
                    int relZ = z & 15;

                    int stateId = section.getBlock(relX, relY, relZ);
                    if (stateId == 0) {
                        continue; // air / unknown, skip quickly
                    }

                    var block = BLOCK_DATA.getBlockDataFromBlockStateId(stateId);
                    if (block == null) {
                        continue;
                    }

                    String name = block.name();
                    if (!name.endsWith("_trapdoor")) {
                        continue;
                    }

                    int distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        bestPos = new BlockPos(x, y, z);
                    }
                }
            }
        }

        return bestPos;
    }

    private BlockPos findAdjacentWalkableBlock(final BlockPos trapdoorPos) {
        if (trapdoorPos == null || CACHE == null || CACHE.getChunkCache() == null) {
            info("Walkable search aborted: missing trapdoorPos or chunk cache");
            return null;
        }

        var chunkCache = CACHE.getChunkCache();

        final int tx = (int) trapdoorPos.x();
        final int ty = (int) trapdoorPos.y();
        final int tz = (int) trapdoorPos.z();

        // check 4 cardinal neighbours around the trapdoor
        int[][] offsets = {
                { 1, 0 },
                { -1, 0 },
                { 0, 1 },
                { 0, -1 }
        };

        for (int[] off : offsets) {
            int x = tx + off[0];
            int z = tz + off[1];
            int groundY = ty - 1; // assume floor is one below trapdoor

            // ground block
            var groundSection = chunkCache.getChunkSection(x, groundY, z);
            if (groundSection == null) {
                continue;
            }

            int relX = x & 15;
            int relY = groundY & 15;
            int relZ = z & 15;

            int groundStateId = groundSection.getBlock(relX, relY, relZ);
            if (groundStateId == 0) {
                // air / unknown not walkable
                continue;
            }

            var groundBlock = BLOCK_DATA.getBlockDataFromBlockStateId(groundStateId);
            if (groundBlock == null) {
                continue;
            }

            String groundName = groundBlock.name();

            if (groundName.contains("water")
                    || groundName.contains("lava")
                    || groundName.endsWith("_trapdoor")
                    || groundName.contains("ladder")
                    || groundName.contains("vine")
                    || groundName.contains("scaffolding")) {
                continue;
            }

            // check the space where the player will stand
            int headY = groundY + 1;
            var headSection = chunkCache.getChunkSection(x, headY, z);
            if (headSection == null) {
                continue;
            }

            int headStateId = headSection.getBlock(x & 15, headY & 15, z & 15);
            if (headStateId != 0) {
                var headBlock = BLOCK_DATA.getBlockDataFromBlockStateId(headStateId);
                if (headBlock != null) {
                    String headName = headBlock.name();
                    if (!headName.contains("air")) {
                        continue;
                    }
                }
            }

            BlockPos walkPos = new BlockPos(x, groundY, z);
            info("Found adjacent walkable block near trapdoor at ["
                    + tx + ", " + ty + ", " + tz + "] -> ["
                    + walkPos.x() + ", " + walkPos.y() + ", " + walkPos.z() + "]");
            return walkPos;
        }

        info("No adjacent walkable block found around trapdoor at ["
                + tx + ", " + ty + ", " + tz + "]");
        return null;
    }

    // ---------------------------------------------------------------------
    //  Anti-stuck load driver.
    //
    //  One active operation, held in ACTIVE, advanced one stage per
    //  ClientBotTick. The ACTIVE reference IS the exclusive lock (non-null ==
    //  busy). A load is a strict linear FSM and every failure funnels exactly
    //  once into RETURNING, so the bot always frees the lock and heads home even
    //  when a stage hangs. Stuck detection is primarily Baritone's own
    //  accepted/failed path result; a per-stage deadline is only a backstop.
    // ---------------------------------------------------------------------
    public enum LoadStart { STARTED, BUSY }

    private enum Stage { NEW, PATHING, INTERACT, RETURNING }

    private static final AtomicReference<PearlOp> ACTIVE = new AtomicReference<>();

    private static final class PearlOp {
        final PearlManager mgr;
        final PearlPlusConfig.StoredPearl pearl;
        final String requester;
        final int tx, ty, tz;                 // interaction target (trapdoor, or stored block if none found)
        final Integer hx, hy, hz;             // resolved home (null => don't return)
        Stage stage = Stage.NEW;
        long stageDeadlineMs;
        PathingRequestFuture path;
        int lookTicksRemaining;
        int lockTimeoutTicks;

        PearlOp(PearlManager mgr, PearlPlusConfig.StoredPearl pearl, String requester,
                int tx, int ty, int tz, Integer hx, Integer hy, Integer hz) {
            this.mgr = mgr;
            this.pearl = pearl;
            this.requester = requester;
            this.tx = tx; this.ty = ty; this.tz = tz;
            this.hx = hx; this.hy = hy; this.hz = hz;
        }
    }

    /** True while a pearl load currently owns the bot. */
    public static boolean isBusy() {
        return ACTIVE.get() != null;
    }

    public LoadStart loadPearl(PearlPlusConfig.StoredPearl pearl, String requesterName) {
        if (pearl == null) {
            return LoadStart.STARTED;
        }
        Proxy proxy = Proxy.getInstance();
        if (proxy == null || !proxy.isConnected() || proxy.isInQueue()) {
            notifier.discordAndIngameNotification(Embed.builder()
                    .title("Can't Load Pearl")
                    .description("Bot is not online")
                    .errorColor());
            return LoadStart.STARTED;
        }
        if (proxy.hasActivePlayer()) {
            notifier.discordAndIngameNotification(Embed.builder()
                    .title("Can't Load Pearl")
                    .description("Player is controlling")
                    .errorColor());
            return LoadStart.STARTED;
        }

        // make sure there is a pearl to drop for the player before walking.
        if (PLUGIN_CONFIG.autoLoad.dropPearlAfterLoad) {
            ensurePearlsAvailable();
        }

        // Resolve the interaction target: the real trapdoor if we can find it,
        // otherwise fall back to the stored pearl block (same pipeline either way).
        BlockPos trapdoorPos = findNearestTrapdoorAround(pearl, 3);
        int tx, ty, tz;
        if (trapdoorPos != null) {
            tx = (int) trapdoorPos.x();
            ty = (int) trapdoorPos.y();
            tz = (int) trapdoorPos.z();
            info("Loading pearl " + pearl.pearlId + " using trapdoor at [" + tx + ", " + ty + ", " + tz + "]");
        } else {
            tx = pearl.x; ty = pearl.y; tz = pearl.z;
            info("No trapdoor detected for pearl " + pearl.pearlId + ", targeting stored block ["
                    + tx + ", " + ty + ", " + tz + "]");
        }

        // Resolve home: a persistent configured home wins; otherwise capture the
        // current position so behaviour matches the old default.
        Integer hx = null, hy = null, hz = null;
        if (PLUGIN_CONFIG.autoLoad.returnToStartPos) {
            PearlPlusConfig.AutoLoadConfig.HomePos home = PLUGIN_CONFIG.autoLoad.home;
            if (home != null) {
                hx = home.x; hy = home.y; hz = home.z;
            } else {
                BlockPos current = CACHE.getPlayerCache().getThePlayer().blockPos();
                hx = (int) current.x(); hy = (int) current.y(); hz = (int) current.z();
            }
        }

        PearlOp op = new PearlOp(this, pearl, requesterName, tx, ty, tz, hx, hy, hz);

        // The reference IS the lock: reject overlapping requests instead of
        // launching a second Baritone chain that fights the first.
        if (!ACTIVE.compareAndSet(null, op)) {
            return LoadStart.BUSY;
        }

        notifier.discordAndIngameNotification(Embed.builder()
                .title("Loading Pearl")
                .addField("Pearl", pearl.pearlId, false)
                .primaryColor());
        // op stays NEW; the next ClientBotTick enters PATHING. Every Baritone /
        // INPUT call happens on the tick thread, so this method never races it.
        return LoadStart.STARTED;
    }

    /** Advances the active load one stage. Called every ClientBotTick. */
    public static void tickLoadDriver() {
        PearlOp op = ACTIVE.get();
        if (op == null) return;
        if (!canOperate()) {
            abort(op, "bot is not in control (offline, queued, or a player took over)");
            return;
        }
        switch (op.stage) {
            case NEW -> enterPathing(op);
            case PATHING -> tickPathing(op);
            case INTERACT -> tickInteract(op);
            case RETURNING -> tickReturning(op);
        }
    }

    /** Called on ClientBotTick.Stopped (disconnect): free the lock, no home path. */
    public static void onClientStopped() {
        PearlOp op = ACTIVE.getAndSet(null);
        if (op == null) return;
        safeStop();
        op.mgr.notifier.discordAndIngameNotification(Embed.builder()
                .title("Pearl Load Failed")
                .description("Bot disconnected mid-load")
                .errorColor());
        LOG.warn("PearlPlus: load aborted because the client stopped");
    }

    private static void enterPathing(PearlOp op) {
        if (GrimInteract.isInPathingRange(op.tx, op.ty, op.tz)) {
            enterInteract(op);
            return;
        }
        op.path = GrimInteract.pathIntoReach(op.tx, op.ty, op.tz);
        op.stage = Stage.PATHING;
        op.stageDeadlineMs = System.currentTimeMillis() + pathTimeoutMs(op.tx, op.ty, op.tz);
        LOG.info("PearlPlus: pathing to pearl {} target [{}, {}, {}]", op.pearl.pearlId, op.tx, op.ty, op.tz);
    }

    private static void tickPathing(PearlOp op) {
        if (op.path != null && op.path.isCompleted()) {
            if (op.path.isAccepted()) {
                enterInteract(op);
            } else {
                fail(op, "no path to the trapdoor");
            }
            return;
        }
        if (System.currentTimeMillis() > op.stageDeadlineMs) {
            safeStop();
            fail(op, "pathing to the trapdoor timed out");
        }
    }

    private static void enterInteract(PearlOp op) {
        op.stage = Stage.INTERACT;
        op.lookTicksRemaining = Math.max(0, PLUGIN_CONFIG.autoLoad.interactLookTicks);
        op.lockTimeoutTicks = Math.max(1, PLUGIN_CONFIG.autoLoad.interactLockTimeoutTicks);
    }

    private static void tickInteract(PearlOp op) {
        GrimInteract.lookAt(op.tx, op.ty, op.tz);
        if (op.lookTicksRemaining > 0) {
            op.lookTicksRemaining--;    // let the look settle before clicking
            return;
        }
        if (GrimInteract.useItemOnIfLookingAt(op.tx, op.ty, op.tz)) {
            var builder = Embed.builder()
                    .title("Pearl Loaded!")
                    .addField("Pearl ID", op.pearl.pearlId, false)
                    .successColor();
            if (op.requester != null) {
                builder.addField("Requested By", op.requester, false);
            }
            op.mgr.notifier.discordAndIngameNotification(builder);
            if (PLUGIN_CONFIG.autoLoad.dropPearlAfterLoad) {
                op.mgr.handlePearlDropAfterLoad(op.requester);
            }
            enterReturning(op);
            return;
        }
        if (--op.lockTimeoutTicks <= 0) {
            fail(op, "could not aim at the trapdoor");
        }
    }

    private static void enterReturning(PearlOp op) {
        if (op.hx == null) {
            finish(op);
            return;
        }
        op.path = GrimInteract.pathHome(op.hx, op.hy, op.hz);
        op.stage = Stage.RETURNING;
        op.stageDeadlineMs = System.currentTimeMillis() + pathTimeoutMs(op.hx, op.hy, op.hz);
    }

    private static void tickReturning(PearlOp op) {
        if (op.path != null && op.path.isCompleted()) {
            if (op.path.isAccepted()) {
                op.mgr.notifier.discordAndIngameNotification(Embed.builder()
                        .description("Returned to start pos")
                        .successColor());
            }
            finish(op);
            return;
        }
        if (System.currentTimeMillis() > op.stageDeadlineMs) {
            safeStop();
            finish(op);     // give up returning home, but still free the lock
        }
    }

    /** Report failure, then head home once. RETURNING failure is terminal (no recursion). */
    private static void fail(PearlOp op, String reason) {
        LOG.warn("PearlPlus: pearl {} load failed: {}", op.pearl.pearlId, reason);
        op.mgr.notifier.discordAndIngameNotification(Embed.builder()
                .title("Pearl Load Failed")
                .description(reason)
                .errorColor());
        enterReturning(op);
    }

    /** Bot lost control mid-op: stop and release the lock without pathing home. */
    private static void abort(PearlOp op, String reason) {
        LOG.warn("PearlPlus: pearl {} load aborted: {}", op.pearl.pearlId, reason);
        safeStop();
        op.mgr.notifier.discordAndIngameNotification(Embed.builder()
                .title("Pearl Load Aborted")
                .description(reason)
                .errorColor());
        finish(op);
    }

    private static void finish(PearlOp op) {
        ACTIVE.compareAndSet(op, null);
    }

    private static boolean canOperate() {
        Proxy proxy = Proxy.getInstance();
        return proxy != null && proxy.isConnected() && !proxy.isInQueue() && !proxy.hasActivePlayer();
    }

    private static void safeStop() {
        try {
            BARITONE.stop();
        } catch (Exception e) {
            LOG.warn("PearlPlus: failed to stop Baritone", e);
        }
    }

    /**
     * Generous, distance-scaled backstop deadline. Baritone's accepted/failed
     * result is the real stuck signal; this only catches the pathological case
     * where the path future never completes, so it must never guillotine a
     * legitimately long journey.
     */
    private static long pathTimeoutMs(int x, int y, int z) {
        long base = Math.max(5_000L, PLUGIN_CONFIG.autoLoad.pathStageTimeoutMs);
        double dist = 0;
        try {
            if (CACHE != null && CACHE.getPlayerCache() != null && CACHE.getPlayerCache().getThePlayer() != null) {
                BlockPos p = CACHE.getPlayerCache().getThePlayer().blockPos();
                double dx = p.x() - x, dy = p.y() - y, dz = p.z() - z;
                dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            }
        } catch (Exception ignored) {
        }
        return base + (long) (dist * 500L);   // +0.5s per block of straight-line distance
    }

    public String pearlsList(UUID ownerUuid) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null || entry.pearls.isEmpty()) return "None";

        StringBuilder sb = new StringBuilder("PearlIDs: ");
        boolean first = true;
        for (Map.Entry<String, PearlPlusConfig.StoredPearl> e : entry.pearls.entrySet()) {
            PearlPlusConfig.StoredPearl pearl = e.getValue();
            if (!first) {
                sb.append(", ");
            }
            sb.append(pearl.pearlId);
            if (!isPearlPresent(pearl)) {
                sb.append("*");
            }
            first = false;
        }
        return sb.toString();
    }

    public String pearlsListWithCoords(UUID ownerUuid) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null || entry.pearls.isEmpty()) return "None";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, PearlPlusConfig.StoredPearl> e : entry.pearls.entrySet()) {
            PearlPlusConfig.StoredPearl pearl = e.getValue();
            sb.append("**").append(pearl.pearlId).append("**");
            sb.append(": ");
            if (CONFIG.discord.reportCoords) {
                sb.append("||[").append(pearl.x).append(", ").append(pearl.y).append(", ").append(pearl.z).append("]||");
            } else {
                sb.append("coords hidden");
            }
            sb.append("\n");
        }
        String result = sb.toString();
        return result.isBlank() ? "None" : result.substring(0, result.length() - 1);
    }

    public String pearlsListWithCoordsAllPlayers() {
        if (PLUGIN_CONFIG.players.isEmpty()) return "None";
        StringBuilder sb = new StringBuilder();
        for (var entry : PLUGIN_CONFIG.players.entrySet()) {
            PearlPlusConfig.PlayerPearls playerPearls = entry.getValue();
            if (playerPearls == null || playerPearls.pearls == null || playerPearls.pearls.isEmpty()) {
                continue;
            }
            String playerName = playerPearls.playerName != null ? playerPearls.playerName : entry.getKey().toString();
            sb.append("**").append(playerName).append("**").append("\n");
            for (PearlPlusConfig.StoredPearl pearl : playerPearls.pearls.values()) {
                sb.append("- ").append(pearl.pearlId);
                sb.append(": ");
                if (CONFIG.discord.reportCoords) {
                    sb.append("||[").append(pearl.x).append(", ").append(pearl.y).append(", ").append(pearl.z).append("]||");
                } else {
                    sb.append("coords hidden");
                }
                sb.append("\n");
            }
            sb.append("\n");
        }
        String result = sb.toString().trim();
        return result.isBlank() ? "None" : result;
    }

    public String nextAvailablePearlId(UUID ownerUuid, String ownerName) {
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        String configuredBase = PLUGIN_CONFIG.defaultPearlId;
        String base;
        if (configuredBase != null && !configuredBase.isBlank()) {
            base = configuredBase;
        } else {
            base = (ownerName == null || ownerName.isBlank()) ? "pearl" : ownerName;
        }
        base = base.replaceAll("\\s+", "");
        if (entry == null || !entry.pearls.containsKey(base)) {
            return base;
        }

        int suffix = 2;
        while (suffix < 10_000) {
            String candidate = base + suffix;
            if (!entry.pearls.containsKey(candidate)) {
                return candidate;
            }
            suffix++;
        }
        return null;
    }

    public void info(String message) {
        LOG.info(message);
    }

    // Check if first hotbar slot (slot 0) contains ender pearls
    private boolean hasPearlsInHotbarSlot0() {
        if (CACHE == null || CACHE.getPlayerCache() == null) {
            return false;
        }
        
        var playerInventory = CACHE.getPlayerCache().getPlayerInventory();
        if (playerInventory == null) {
            return false;
        }
        
        var itemStack = playerInventory.get(36); // Hotbar slot 0 = index 36
        if (itemStack == null) {
            return false;
        }
        
        return isEnderPearl(itemStack);
    }

    // Find pearls in inventory and move to hotbar slot 0
    private boolean ensurePearlsAvailable() {
        if (hasPearlsInHotbarSlot0()) {
            return true;
        }
        
        // Search for pearls in inventory
        int pearlSlot = findEnderPearlInInventory();
        if (pearlSlot == -1) {
            return false; // No pearls found
        }
        
        // Move pearls to hotbar slot 0
        try {
            INVENTORY.submit(InventoryActionRequest.builder()
                .owner(this)
                .actions(new MoveToHotbarSlot(pearlSlot, MoveToHotbarAction.SLOT_1))
                .priority(1000)
                .build());
                info("Moved pearls to hotbar");
            return true;
        } catch (Exception e) {
            LOG.warn("Failed to move pearls to hotbar slot 0", e);
            return false;
        }
    }

    // Drop one pearl from hotbar slot 0
    private void dropPearlFromHotbarSlot0() {
        try {
            INVENTORY.submit(InventoryActionRequest.builder()
                .owner(this)
                .actions(new DropItem(36, org.geysermc.mcprotocollib.protocol.data.game.inventory.DropItemAction.DROP_FROM_SELECTED))
                .priority(1000)
                .build());
        } catch (Exception e) {
            LOG.warn("Failed to drop pearl from hotbar slot 0", e);
        }
    }

    // Send out-of-pearls message to player
    private void sendOutOfPearlsMessage(String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return;
        }
        
        String message = "I'm all out of pearls, can you give me some?";
        notifier.sendClientPacketAsync(ChatUtil.getWhisperChatPacket(playerName, message));
        info("Sent out-of-pearls message to " + playerName);
    }

    /**
     * Drops a new pearl to the player that just got teleported.
     * Will beg them for a restock if the bot ran out of pearls.
     * 
     * @param playerName    
     */
    public void handlePearlDropAfterLoad(String playerName) {
        if (!PLUGIN_CONFIG.autoLoad.dropPearlAfterLoad) {
            return;
        }
        
        if (playerName == null || playerName.isBlank()) {
            return;
        }
        
        info("Attempting to drop pearl for " + playerName);
        
        if (ensurePearlsAvailable()) {
            dropPearlFromHotbarSlot0();
            info("Successfully dropped pearl for " + playerName);
        } else {
            sendOutOfPearlsMessage(playerName);
            info("No pearls available to drop for " + playerName + ". Begged them to drop me some.");
        }
    }

    private boolean isEnderPearl(Object itemStack) {
        if (itemStack == null) {
            return false;
        }
        
        try {
            // Check if it's an ItemStack and get the item ID
            int itemId = -1;
            if (itemStack instanceof org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack) {
                itemId = ((org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack) itemStack).getId();
            } else if (itemStack instanceof com.zenith.cache.data.inventory.Container) {
                // Handle Container.EMPTY_STACK case
                return false;
            }
            
            if (itemId == -1) {
                return false;
            }
            
            ItemData itemData = ItemRegistry.REGISTRY.get(itemId);
            if (itemData == null) {
                return false;
            }

            String itemName = itemData.name();
            
            return itemName != null && (
            "ENDER_PEARL".equals(itemName) ||
            "ender_pearl".equals(itemName) ||
            itemName.contains("ENDER_PEARL") ||
            itemName.contains("ender_pearl")
        );

        } catch (Exception e) {
            LOG.debug("Error checking if item is ender pearl", e);
            return false;
        }
    }

    // Helper method to find ender pearls in inventory
    private int findEnderPearlInInventory() {
        if (CACHE == null || CACHE.getPlayerCache() == null) {
            return -1;
        }
        
        var playerInventory = CACHE.getPlayerCache().getPlayerInventory();
        if (playerInventory == null) {
            return -1;
        }
        
        // Search through all inventory slots (9-44, excluding hotbar 36-44)
        for (int i = 9; i < playerInventory.size(); i++) {
            var itemStack = playerInventory.get(i);
            if (itemStack != null && isEnderPearl(itemStack)) {
                return i;
            }
        }
        
        return -1;
    }

    /**
     * Returns the amount of pearls a player has left in the stasis. 
     * 
     * @param ownerUuid UUID of the player we want to check the pearlcount for. 
     * @return  Pearlcount
     */
    public int countPresentPearls(UUID ownerUuid) {
        if (ownerUuid == null) return 0;
        PearlPlusConfig.PlayerPearls entry = PLUGIN_CONFIG.players.get(ownerUuid);
        if (entry == null || entry.pearls == null) return 0;
        
        int presentCount = 0;
        for (PearlPlusConfig.StoredPearl pearl : entry.pearls.values()) {
            if (isPearlPresent(pearl)) {
                presentCount++;
            }
        }
        
        return presentCount;
    }

    /**
     * Looks up the uuid from a playername. 
     * 
     * @param username
     * @return
     */
    public UUID getUuidFromUsername(String username) {
        if (username == null || username.isBlank()) return null;
        
        for (var entry : PLUGIN_CONFIG.players.entrySet()) {
            UUID uuid = entry.getKey();
            PearlPlusConfig.PlayerPearls playerPearls = entry.getValue();
            if (playerPearls != null && username.equals(playerPearls.playerName)) {
                return uuid;
            }
        }
        return null;
    }
}
