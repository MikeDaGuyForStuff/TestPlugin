package com.mikedaguy.magic;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Optional Multiverse-Core integration, done entirely via reflection so this plugin
 * has no compile- or run-time dependency on Multiverse-Core's classes (or its vavr
 * dependency, which isn't reliably exposed on the compile classpath). If
 * Multiverse-Core isn't installed, or its API shape doesn't match what's expected
 * here, everything falls back to plain Bukkit world spawns.
 */
public class MultiverseHook {

    private final JavaPlugin plugin;
    private boolean available = false;
    private Object worldManager;

    public MultiverseHook(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        Plugin multiverse = Bukkit.getPluginManager().getPlugin("Multiverse-Core");
        if (multiverse == null || !multiverse.isEnabled()) {
            plugin.getLogger().info("Multiverse-Core not found - duel arenas will use vanilla world spawns.");
            return;
        }
        try {
            Class<?> apiClass = Class.forName("org.mvplugins.multiverse.core.MultiverseCoreApi");
            boolean loaded = (boolean) apiClass.getMethod("isLoaded").invoke(null);
            if (!loaded) {
                plugin.getLogger().info("Multiverse-Core found but its API isn't ready yet - falling back to vanilla world spawns.");
                return;
            }
            Object coreApi = apiClass.getMethod("get").invoke(null);
            worldManager = coreApi.getClass().getMethod("getWorldManager").invoke(coreApi);
            available = true;
            plugin.getLogger().info("Multiverse-Core detected - duel arenas will use Multiverse-managed spawns where available.");
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().warning("Multiverse-Core is installed but couldn't be hooked into (" + e + ") - falling back to vanilla world spawns.");
            worldManager = null;
            available = false;
        }
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isManagedWorld(String worldName) {
        if (!available) {
            return false;
        }
        try {
            Object result = worldManager.getClass().getMethod("isWorld", String.class).invoke(worldManager, worldName);
            return (boolean) result;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Resolves the spawn location for a world, preferring the Multiverse-configured
     * spawn if the world is Multiverse-managed and loaded, otherwise falling back to
     * the plain Bukkit world spawn.
     */
    public Location getWorldSpawn(String worldName) {
        if (available) {
            try {
                Object option = worldManager.getClass().getMethod("getLoadedWorld", String.class).invoke(worldManager, worldName);
                boolean defined = (boolean) option.getClass().getMethod("isDefined").invoke(option);
                if (defined) {
                    Object loadedWorld = option.getClass().getMethod("get").invoke(option);
                    Object spawn = loadedWorld.getClass().getMethod("getSpawnLocation").invoke(loadedWorld);
                    if (spawn instanceof Location location) {
                        return location;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                plugin.getLogger().warning("Multiverse-Core spawn lookup failed for world '" + worldName + "': " + e);
            }
        }
        World world = Bukkit.getWorld(worldName);
        return world != null ? world.getSpawnLocation() : null;
    }
}
