package com.mikedaguy.magic.arena;

import com.mikedaguy.magic.MultiverseHook;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class ArenaManager {

    private final JavaPlugin plugin;
    private final MultiverseHook multiverseHook;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();
    private final File file;

    public ArenaManager(JavaPlugin plugin, MultiverseHook multiverseHook) {
        this.plugin = plugin;
        this.multiverseHook = multiverseHook;
        this.file = new File(plugin.getDataFolder(), "arenas.yml");
    }

    public boolean createArena(String name, String worldName) {
        String key = name.toLowerCase();
        if (arenas.containsKey(key)) {
            return false;
        }
        Arena arena = new Arena(name, worldName);
        Location worldSpawn = multiverseHook.getWorldSpawn(worldName);
        if (worldSpawn != null) {
            // Seed both spawns with the world spawn so the arena is usable immediately;
            // admins can refine with /duelarena setspawn1|2.
            arena.setSpawn1(worldSpawn);
            arena.setSpawn2(worldSpawn.clone().add(2, 0, 2));
        }
        arenas.put(key, arena);
        save();
        return true;
    }

    public boolean removeArena(String name) {
        boolean removed = arenas.remove(name.toLowerCase()) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    public Arena getArena(String name) {
        return arenas.get(name.toLowerCase());
    }

    public Collection<Arena> getArenas() {
        return arenas.values();
    }

    public List<String> getArenaNames() {
        return new ArrayList<>(arenas.keySet());
    }

    public Optional<Arena> findFreeArena() {
        for (Arena arena : arenas.values()) {
            if (!arena.isInUse() && arena.isReady() && Bukkit.getWorld(arena.getWorldName()) != null) {
                return Optional.of(arena);
            }
        }
        return Optional.empty();
    }

    public World resolveWorld(Arena arena) {
        return Bukkit.getWorld(arena.getWorldName());
    }

    public void load() {
        arenas.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection arenasSection = config.getConfigurationSection("arenas");
        if (arenasSection == null) {
            return;
        }
        for (String key : arenasSection.getKeys(false)) {
            ConfigurationSection section = arenasSection.getConfigurationSection(key);
            if (section == null) continue;
            String worldName = section.getString("world");
            if (worldName == null) continue;
            Arena arena = new Arena(section.getString("name", key), worldName);
            if (section.contains("spawn1.x")) {
                arena.loadSpawn1(
                        section.getDouble("spawn1.x"),
                        section.getDouble("spawn1.y"),
                        section.getDouble("spawn1.z"),
                        (float) section.getDouble("spawn1.yaw"),
                        (float) section.getDouble("spawn1.pitch")
                );
            }
            if (section.contains("spawn2.x")) {
                arena.loadSpawn2(
                        section.getDouble("spawn2.x"),
                        section.getDouble("spawn2.y"),
                        section.getDouble("spawn2.z"),
                        (float) section.getDouble("spawn2.yaw"),
                        (float) section.getDouble("spawn2.pitch")
                );
            }
            arenas.put(key, arena);
        }
    }

    public void save() {
        YamlConfiguration config = new YamlConfiguration();
        for (Arena arena : arenas.values()) {
            String path = "arenas." + arena.getName().toLowerCase();
            config.set(path + ".name", arena.getName());
            config.set(path + ".world", arena.getWorldName());
            if (arena.hasSpawn1()) {
                double[] s1 = arena.rawSpawn1();
                config.set(path + ".spawn1.x", s1[0]);
                config.set(path + ".spawn1.y", s1[1]);
                config.set(path + ".spawn1.z", s1[2]);
                config.set(path + ".spawn1.yaw", s1[3]);
                config.set(path + ".spawn1.pitch", s1[4]);
            }
            if (arena.hasSpawn2()) {
                double[] s2 = arena.rawSpawn2();
                config.set(path + ".spawn2.x", s2[0]);
                config.set(path + ".spawn2.y", s2[1]);
                config.set(path + ".spawn2.z", s2[2]);
                config.set(path + ".spawn2.yaw", s2[3]);
                config.set(path + ".spawn2.pitch", s2[4]);
            }
        }
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save arenas.yml: " + e.getMessage());
        }
    }
}
