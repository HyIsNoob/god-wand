package net.godwand.skill;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.godwand.GodWandMod;
import net.godwand.config.GodWandConfig;
import net.godwand.item.GodWandItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-world persistence for toggleable player skill states (Spatial Path & Block Dominion)
 * so leaving and rejoining a singleplayer or multiplayer world keeps active states and orbiting blocks intact.
 */
public final class PlayerSkillPersistence {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<Map<String, Entry>>() {}.getType();
    private static final String FILE_NAME = "godwand_player_states.json";

    private static final Set<UUID> SAVED_DURING_STOP = ConcurrentHashMap.newKeySet();
    private static final Object LOCK = new Object();
    private static Path loadedPath;
    private static Map<String, Entry> cache = new LinkedHashMap<>();

    public static final class Entry {
        public boolean spatialPath;
        public String dominionMode = "OFF";
        public boolean dominionConjured;
        public List<String> dominionBlocks = new ArrayList<>();

        public boolean isEmpty() {
            return !spatialPath && (dominionMode == null || "OFF".equalsIgnoreCase(dominionMode));
        }
    }

    private PlayerSkillPersistence() {}

    public static void clearRuntime() {
        synchronized (LOCK) {
            SAVED_DURING_STOP.clear();
            loadedPath = null;
            cache = new LinkedHashMap<>();
        }
    }

    /** Saves all currently online players before SERVER_STOPPING clears runtime maps. */
    public static void saveAllBeforeStop(MinecraftServer server) {
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (SAVED_DURING_STOP.add(player.getUUID())) {
                savePlayerInternal(player);
            }
        }
    }

    /** Saves a disconnecting player's active Spatial Path & Block Dominion state to the world's data folder. */
    public static void saveOnDisconnect(ServerPlayer player) {
        if (player == null) return;
        if (SAVED_DURING_STOP.contains(player.getUUID())) return;
        savePlayerInternal(player);
    }

    /** Clears saved toggle state when the player dies so respawns start clean. */
    public static void clearSaved(ServerPlayer player) {
        if (player == null) return;
        MinecraftServer server = player.level().getServer();
        if (server == null) return;
        Path path = worldStatePath(server);
        synchronized (LOCK) {
            ensureLoaded(path);
            if (cache.remove(player.getUUID().toString()) != null) {
                writeToPath(path, cache);
            }
        }
    }

    /** Restores saved Spatial Path & Block Dominion state when a player rejoins the world. */
    public static void restoreOnJoin(ServerPlayer player) {
        if (player == null) return;
        net.godwand.config.GodWandConfigSync.sendToPlayer(player);
        SAVED_DURING_STOP.remove(player.getUUID());
        // Missing gravity is saved with a player who quit in flight, but the flight itself never is.
        if (player.isNoGravity()) player.setNoGravity(false);
        MinecraftServer server = player.level().getServer();
        if (server == null) return;

        Entry saved;
        Path path = worldStatePath(server);
        synchronized (LOCK) {
            ensureLoaded(path);
            saved = cache.get(player.getUUID().toString());
        }
        if (saved == null || saved.isEmpty()) return;
        if (!player.isAlive() || player.isSpectator() || !SpatialPathWalker.hasGodWand(player)) return;

        String dimId = extractDimensionId(player.level().dimension().toString());
        if (dimId != null && !GodWandConfig.SERVER.isDimensionAllowed(dimId)) return;

        if (saved.spatialPath && SkillAccess.allows(player, GodWandItem.MODE_SPATIAL_PATH)) {
            SpatialPathWalker.restoreActive(player);
        }

        BlockDominionRules.Mode mode = parseMode(saved.dominionMode);
        if (mode != BlockDominionRules.Mode.OFF
                && SkillAccess.allows(player, GodWandItem.MODE_BLOCK_DOMINION)) {
            List<BlockState> blocks = resolveBlockStates(saved.dominionBlocks);
            BlockDominionManager.restoreFromPersistence(player, mode, blocks, saved.dominionConjured);
        }
    }

    private static void savePlayerInternal(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return;
        boolean spatial = SpatialPathWalker.isActive(player);
        BlockDominionManager.SavedState dom = BlockDominionManager.snapshotForPersistence(player);

        Entry entry = new Entry();
        entry.spatialPath = spatial;
        if (dom != null && dom.mode() != BlockDominionRules.Mode.OFF) {
            entry.dominionMode = dom.mode().name();
            entry.dominionConjured = dom.conjured();
            entry.dominionBlocks = new ArrayList<>(dom.blockIds());
        } else {
            entry.dominionMode = "OFF";
        }

        Path path = worldStatePath(server);
        synchronized (LOCK) {
            ensureLoaded(path);
            String key = player.getUUID().toString();
            if (entry.isEmpty()) {
                if (cache.remove(key) != null) {
                    writeToPath(path, cache);
                }
            } else {
                cache.put(key, entry);
                writeToPath(path, cache);
            }
        }
    }

    private static Path worldStatePath(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_NAME);
    }

    private static void ensureLoaded(Path path) {
        if (path.equals(loadedPath)) return;
        cache = loadFromPath(path);
        loadedPath = path;
    }

    public static Map<String, Entry> loadFromPath(Path path) {
        Map<String, Entry> result = new LinkedHashMap<>();
        if (path == null || !Files.exists(path)) return result;
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            Map<String, Entry> parsed = JSON.fromJson(raw, MAP_TYPE);
            if (parsed != null) {
                for (var e : parsed.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                        result.put(e.getKey(), e.getValue());
                    }
                }
            }
        } catch (Exception ex) {
            GodWandMod.LOGGER.warn("Failed to load God Wand player skill states from {}", path, ex);
        }
        return result;
    }

    public static void writeToPath(Path path, Map<String, Entry> entries) {
        if (path == null) return;
        try {
            Path parent = path.getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.writeString(path, JSON.toJson(entries == null ? Collections.emptyMap() : entries), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            GodWandMod.LOGGER.warn("Failed to save God Wand player skill states to {}", path, ex);
        }
    }

    public static String extractDimensionId(String resourceKeyString) {
        if (resourceKeyString == null) return null;
        int slash = resourceKeyString.indexOf(" / ");
        int end = resourceKeyString.lastIndexOf(']');
        if (slash >= 0 && end > slash + 3) {
            return resourceKeyString.substring(slash + 3, end).trim();
        }
        return null;
    }

    public static BlockDominionRules.Mode parseMode(String raw) {
        if (raw == null) return BlockDominionRules.Mode.OFF;
        if ("MANUAL".equalsIgnoreCase(raw)) return BlockDominionRules.Mode.MANUAL;
        if ("AUTO".equalsIgnoreCase(raw)) return BlockDominionRules.Mode.AUTO;
        return BlockDominionRules.Mode.OFF;
    }

    private static List<BlockState> resolveBlockStates(List<String> blockIds) {
        if (blockIds == null || blockIds.isEmpty()) return Collections.emptyList();
        Map<String, Block> lookup = new HashMap<>();
        for (String id : blockIds) {
            if (id != null && !id.isEmpty()) lookup.put(id, null);
        }
        int remaining = lookup.size();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (remaining <= 0) break;
            String key = BuiltInRegistries.BLOCK.getKey(block).toString();
            if (lookup.containsKey(key) && lookup.get(key) == null) {
                lookup.put(key, block);
                remaining--;
            }
        }
        List<BlockState> out = new ArrayList<>(blockIds.size());
        for (String id : blockIds) {
            Block b = id == null ? null : lookup.get(id);
            if (b != null && b != Blocks.AIR) {
                out.add(b.defaultBlockState());
            }
        }
        return out;
    }
}
