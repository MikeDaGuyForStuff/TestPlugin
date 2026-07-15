package com.mikedaguy.magic;

import io.vavr.control.Option;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.mvplugins.multiverse.core.MultiverseCoreApi;
import org.mvplugins.multiverse.core.world.LoadedMultiverseWorld;

/**
 * Optional Multiverse-Core integration. All direct references to Multiverse-Core's
 * classes are isolated to this file and only ever invoked when Multiverse-Core is
 * confirmed present, so the plugin still works fine on servers without it installed.
 */
public class MultiverseHook {

    private final JavaPlugin plugin;
    private boolean available = false;

    public MultiverseHook(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        Plugin multiverse = Bukkit.getPluginManager().getPlugin("Multiverse-Core");
        if (multiverse != null && multiverse.isEnabled() && MultiverseCoreApi.isLoaded()) {
            available = true;
            plugin.getLogger().info("Multiverse-Core detected - duel arenas will use Multiverse-managed worlds and spawns where available.");
        } else {
            available = false;
            plugin.getLogger().info("Multiverse-Core not found - duel arenas will fall back to vanilla world spawns.");
        }
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isManagedWorld(String worldName) {
        if (!available) {
            return false;
        }
        return MultiverseCoreApi.get().getWorldManager().isWorld(worldName);
    }

    /**
     * Resolves the spawn location for a world, preferring the Multiverse-configured
     * spawn if the world is Multiverse-managed and loaded, otherwise falling back to
     * the plain Bukkit world spawn.
     */
    public Location getWorldSpawn(String worldName) {
        if (available) {
            Option<LoadedMultiverseWorld> mvWorld = MultiverseCoreApi.get().getWorldManager().getLoadedWorld(worldName);
            if (mvWorld.isDefined()) {
                return mvWorld.get().getSpawnLocation();
            }
        }
        World world = Bukkit.getWorld(worldName);
        return world != null ? world.getSpawnLocation() : null;
    }
}
