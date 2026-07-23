package com.mikedaguy.magic.npc;

import com.mikedaguy.magic.arena.Arena;
import com.mikedaguy.magic.arena.ArenaManager;
import com.mikedaguy.magic.duel.Duel;
import com.mikedaguy.magic.duel.DuelManager;
import com.mikedaguy.magic.duel.PlayerSnapshot;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Backs the /duelnpc queue NPCs: right-clicking one drops a player into a free instance
 * of its arena, and once two players are waiting in the same instance a duel auto-starts
 * via DuelManager. When every existing instance for an arena is occupied, a fresh one is
 * cloned on demand from the original arena's world so more duels can run side by side.
 */
public class NpcArenaManager implements Listener {

    private final JavaPlugin plugin;
    private final ArenaManager arenaManager;
    private final DuelManager duelManager;

    // base arena name -> ordered list of arena instance names belonging to it (index 0 is the base arena itself)
    private final Map<String, List<String>> instancesByBase = new HashMap<>();
    // instance arena name -> the single player waiting there for an opponent (absent once a duel has started)
    private final Map<String, UUID> waitingOccupant = new HashMap<>();
    // player -> instance arena name they currently occupy, whether waiting or mid-duel
    private final Map<UUID, String> occupantInstance = new HashMap<>();
    // player -> their pre-queue inventory/location, captured (and cleared out) at join time so
    // they hold nothing while waiting; consumed either by a duel starting or by them leaving the queue
    private final Map<UUID, PlayerSnapshot> pendingSnapshots = new HashMap<>();
    // base arena names currently being cloned, so a flurry of joins doesn't spawn duplicate worlds
    private final Set<String> cloningInProgress = new HashSet<>();

    public NpcArenaManager(JavaPlugin plugin, ArenaManager arenaManager, DuelManager duelManager) {
        this.plugin = plugin;
        this.arenaManager = arenaManager;
        this.duelManager = duelManager;
    }

    public void registerBaseArena(String baseArenaName) {
        instancesByBase.computeIfAbsent(baseArenaName, k -> {
            List<String> instances = new ArrayList<>();
            instances.add(baseArenaName);
            // Re-adopt instances cloned in earlier sessions ("<base>_2", "_3", ...): they're
            // still in arenas.yml and on disk, so reusing them avoids re-cloning worlds (and
            // avoids a fresh clone colliding with an existing folder) after every restart.
            for (int i = 2; ; i++) {
                String candidate = instanceName(baseArenaName, i);
                if (arenaManager.getArena(candidate) == null) break;
                instances.add(candidate);
            }
            return instances;
        });
    }

    private static String instanceName(String baseArenaName, int index) {
        return (baseArenaName + "_" + index).toLowerCase();
    }

    /**
     * Where an instance world's folder belongs: alongside the base world's own folder. Using
     * the base world's real folder keeps this correct on both the modern dimension layout
     * (&lt;level&gt;/dimensions/&lt;namespace&gt;/&lt;name&gt;) and the legacy flat one
     * (&lt;server root&gt;/&lt;name&gt;).
     */
    private static File instanceFolder(String name, World layoutReference) {
        return new File(layoutReference.getWorldFolder().getParentFile(), name);
    }

    /**
     * Builds a creator that lands the world in the same place (and key namespace) as the
     * base world, so cloned instances load from the folder we actually copied.
     */
    private static WorldCreator creatorFor(String name, World layoutReference) {
        File namespaceDir = layoutReference.getWorldFolder().getParentFile();
        File dimensionsDir = namespaceDir != null ? namespaceDir.getParentFile() : null;
        if (dimensionsDir != null && dimensionsDir.getName().equals("dimensions")) {
            NamespacedKey key = NamespacedKey.fromString(namespaceDir.getName() + ":" + name);
            if (key != null) {
                return WorldCreator.ofNameAndKey(name, key);
            }
        }
        return new WorldCreator(name);
    }

    /**
     * Resolves an instance's world, loading it from disk when it exists but isn't loaded -
     * the case for instances cloned before the last restart.
     */
    private World ensureWorldLoaded(Arena arena, World layoutReference) {
        World world = arenaManager.resolveWorld(arena);
        if (world != null || layoutReference == null) return world;

        File folder = instanceFolder(arena.getWorldName(), layoutReference);
        if (!folder.isDirectory()) return null;
        plugin.getLogger().info("Loading previously cloned arena world '" + arena.getWorldName() + "'.");
        return createInstanceWorld(arena.getWorldName(), layoutReference);
    }

    /**
     * Loads/creates an instance world whose folder already holds the cloned terrain, matching
     * the base world's seed, environment and generator so any chunks generated beyond the
     * copied region files still line up. Falls back to a plain name-only creator if the
     * namespaced key is rejected.
     */
    private World createInstanceWorld(String name, World baseWorld) {
        try {
            return Bukkit.createWorld(creatorFor(name, baseWorld).copy(baseWorld));
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Keyed world creation failed for '" + name + "' ("
                    + e.getMessage() + ") - retrying with a plain name.");
            try {
                return Bukkit.createWorld(new WorldCreator(name).copy(baseWorld));
            } catch (RuntimeException e2) {
                plugin.getLogger().warning("Failed to create arena instance world '" + name + "': " + e2);
                return null;
            }
        }
    }

    public void handleInteract(Player player, String baseArenaName) {
        if (duelManager.isDueling(player)) {
            player.sendMessage("§cYou're already in a duel.");
            return;
        }
        if (occupantInstance.containsKey(player.getUniqueId())) {
            player.sendMessage("§cYou're already queued for a duel.");
            return;
        }
        if (arenaManager.getArena(baseArenaName) == null) {
            player.sendMessage("§cThis duel NPC's arena is no longer configured.");
            return;
        }
        registerBaseArena(baseArenaName);
        List<String> instances = instancesByBase.get(baseArenaName);
        // The base arena's world doubles as the layout reference for locating/loading
        // instance worlds, and as the source for cloning new ones.
        World baseWorld = arenaManager.resolveWorld(arenaManager.getArena(baseArenaName));

        // 1. Someone already waiting in one of this arena's instances? Pair up and start.
        for (String instanceName : new ArrayList<>(instances)) {
            UUID waitingId = waitingOccupant.get(instanceName);
            if (waitingId == null) continue;
            Player waitingPlayer = Bukkit.getPlayer(waitingId);
            if (waitingPlayer == null || !waitingPlayer.isOnline()) {
                waitingOccupant.remove(instanceName);
                occupantInstance.remove(waitingId);
                pendingSnapshots.remove(waitingId);
                continue;
            }
            Arena arena = arenaManager.getArena(instanceName);
            if (arena == null) continue;

            waitingOccupant.remove(instanceName);
            occupantInstance.put(player.getUniqueId(), instanceName);
            player.sendMessage("§aAn opponent was found! Starting the duel...");

            PlayerSnapshot waitingSnapshot = pendingSnapshots.remove(waitingId);
            Map<UUID, PlayerSnapshot> preCaptured = waitingSnapshot != null
                    ? Map.of(waitingId, waitingSnapshot)
                    : Map.of();
            duelManager.startDuel(waitingPlayer, player, arena, preCaptured);
            return;
        }

        // 2. A completely empty instance we can reuse instead of cloning a new one?
        for (String instanceName : instances) {
            Arena arena = arenaManager.getArena(instanceName);
            if (arena != null && !arena.isInUse() && !waitingOccupant.containsKey(instanceName)) {
                joinAsWaiting(player, instanceName, baseWorld);
                return;
            }
        }

        // 3. Every instance is occupied - clone a fresh one from the base arena's world.
        cloneAndJoin(player, baseArenaName, instances, baseWorld);
    }

    private void joinAsWaiting(Player player, String instanceName, World layoutReference) {
        Arena arena = arenaManager.getArena(instanceName);
        World world = ensureWorldLoaded(arena, layoutReference);
        if (world == null) {
            player.sendMessage("§cThat arena's world isn't loaded right now.");
            return;
        }
        Location spawn = arena.getSpawn1(world);
        if (spawn == null) {
            player.sendMessage("§cThat arena has no spawn point configured yet.");
            return;
        }
        pendingSnapshots.put(player.getUniqueId(), PlayerSnapshot.capture(player));
        player.getInventory().clear();

        waitingOccupant.put(instanceName, player.getUniqueId());
        occupantInstance.put(player.getUniqueId(), instanceName);
        player.teleport(spawn);
        player.sendMessage("§eYou've entered the duel queue empty-handed. Waiting for an opponent to join...");
    }

    private void cloneAndJoin(Player player, String baseArenaName, List<String> instances, World baseWorld) {
        if (!cloningInProgress.add(baseArenaName)) {
            player.sendMessage("§eA new arena instance is already being prepared for this queue - try again in a few seconds.");
            return;
        }

        Arena baseArena = arenaManager.getArena(baseArenaName);
        if (baseWorld == null) {
            cloningInProgress.remove(baseArenaName);
            player.sendMessage("§cThe base arena world isn't loaded right now.");
            return;
        }

        String newName = instanceName(baseArenaName, instances.size() + 1);
        player.sendMessage("§eAll arenas for '" + baseArenaName + "' are in use - preparing a new one, hang tight...");

        baseWorld.save();
        // Copy from the world's REAL folder rather than guessing the path: modern Minecraft
        // stores worlds as <level>/dimensions/<namespace>/<name>, not <server root>/<name>.
        Path source = baseWorld.getWorldFolder().toPath();
        Path target = instanceFolder(newName, baseWorld).toPath();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean copied = true;
            try {
                copyWorldFolder(source, target);
            } catch (IOException e) {
                copied = false;
                plugin.getLogger().warning("Failed to clone arena world '" + baseWorld.getName()
                        + "' from " + source + " to " + target + ": " + e);
            }

            boolean finalCopied = copied;
            Bukkit.getScheduler().runTask(plugin, () -> {
                cloningInProgress.remove(baseArenaName);
                if (!finalCopied) {
                    if (player.isOnline()) player.sendMessage("§cFailed to prepare a new arena instance. Please try again.");
                    return;
                }
                World clonedWorld = createInstanceWorld(newName, baseWorld);
                if (clonedWorld == null) {
                    if (player.isOnline()) player.sendMessage("§cFailed to load the new arena instance.");
                    return;
                }
                arenaManager.createArena(newName, newName);
                Arena clonedArena = arenaManager.getArena(newName);
                // The clone is a byte-for-byte copy of the base world, so the base arena's
                // spawn points are exactly right for it - far better than the world-spawn
                // defaults createArena seeds.
                if (clonedArena != null && baseArena != null) {
                    Location spawn1 = baseArena.getSpawn1(clonedWorld);
                    Location spawn2 = baseArena.getSpawn2(clonedWorld);
                    if (spawn1 != null) clonedArena.setSpawn1(spawn1);
                    if (spawn2 != null) clonedArena.setSpawn2(spawn2);
                    arenaManager.save();
                }
                instances.add(newName);
                if (player.isOnline()) {
                    joinAsWaiting(player, newName, baseWorld);
                }
            });
        });
    }

    private static void copyWorldFolder(Path source, Path target) throws IOException {
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                if (isWorldIdentityFile(path)) continue;

                Path dest = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) {
                    Files.createDirectories(dest);
                } else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(path, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        // A previous (failed) clone attempt may have left an identity file behind; the copy
        // above skips those, so delete any stale one rather than inheriting it.
        Files.deleteIfExists(target.resolve("data").resolve("paper").resolve("metadata.dat"));
        Files.deleteIfExists(target.resolve("uid.dat"));
    }

    /**
     * Files that carry a world's unique identity and must NOT be cloned - Paper refuses to
     * load a world whose metadata duplicates an existing one ("is a duplicate of another
     * world and has been prevented from loading"). data/paper/metadata.dat holds the world
     * uuid on modern versions; uid.dat is its legacy equivalent. Skipping them lets Paper
     * mint a fresh identity for the clone.
     */
    private static boolean isWorldIdentityFile(Path path) {
        String fileName = path.getFileName().toString();
        if (fileName.equals("session.lock") || fileName.equals("uid.dat")) return true;
        Path parent = path.getParent();
        return fileName.equals("metadata.dat")
                && parent != null && parent.getFileName().toString().equals("paper");
    }

    /**
     * Hooked into DuelManager.onDuelEnd so a finished round (win, loss, or forfeit) frees
     * its instance for reuse by the next pair of players, regardless of how it ended.
     */
    public void handleDuelEnd(Duel duel) {
        String instanceName = duel.getArena().getName();
        if (!isTrackedInstance(instanceName)) return;
        occupantInstance.remove(duel.getPlayer1());
        occupantInstance.remove(duel.getPlayer2());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String instanceName = occupantInstance.get(uuid);
        if (instanceName == null) return;

        UUID waitingId = waitingOccupant.get(instanceName);
        if (waitingId != null && waitingId.equals(uuid)) {
            // Was waiting alone with no duel started yet - free the slot and give back
            // whatever they had before joining the queue.
            waitingOccupant.remove(instanceName);
            occupantInstance.remove(uuid);
            PlayerSnapshot snapshot = pendingSnapshots.remove(uuid);
            if (snapshot != null) {
                snapshot.restoreInventoryAndState(player);
                if (!player.getLocation().getWorld().equals(snapshot.getLocation().getWorld())
                        || player.getLocation().distanceSquared(snapshot.getLocation()) > 1.0) {
                    player.teleport(snapshot.getLocation());
                }
            }
        }
        // If they were mid-duel instead, DuelManager's own quit handler resolves the duel
        // (forfeit win + snapshot restore) and handleDuelEnd() clears occupantInstance then.
    }

    private boolean isTrackedInstance(String instanceName) {
        for (List<String> instances : instancesByBase.values()) {
            if (instances.contains(instanceName)) return true;
        }
        return false;
    }
}
