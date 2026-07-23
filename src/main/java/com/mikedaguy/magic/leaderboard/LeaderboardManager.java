package com.mikedaguy.magic.leaderboard;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks each player's duel wins/losses across restarts, persisted to leaderboard.yml.
 * Fed by DuelManager.onDuelResult, which only fires when a duel actually resolved to a
 * winner (not on an inconclusive end).
 */
public class LeaderboardManager {

    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, PlayerRecord> records = new HashMap<>();

    public LeaderboardManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "leaderboard.yml");
    }

    public void recordResult(UUID winnerId, UUID loserId) {
        PlayerRecord winnerRecord = records.computeIfAbsent(winnerId, k -> new PlayerRecord("Unknown", 0, 0));
        winnerRecord.incrementWins();
        updateName(winnerId, winnerRecord);

        PlayerRecord loserRecord = records.computeIfAbsent(loserId, k -> new PlayerRecord("Unknown", 0, 0));
        loserRecord.incrementLosses();
        updateName(loserId, loserRecord);

        save();
    }

    private void updateName(UUID uuid, PlayerRecord record) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            record.setName(player.getName());
        }
    }

    /**
     * Returns up to `limit` records sorted by wins (descending), ties broken by fewest losses.
     */
    public List<Map.Entry<UUID, PlayerRecord>> getTop(int limit) {
        List<Map.Entry<UUID, PlayerRecord>> sorted = new ArrayList<>(records.entrySet());
        sorted.sort(Comparator.<Map.Entry<UUID, PlayerRecord>>comparingInt(e -> e.getValue().getWins()).reversed()
                .thenComparingInt(e -> e.getValue().getLosses()));
        return sorted.subList(0, Math.min(limit, sorted.size()));
    }

    public void load() {
        records.clear();
        if (!file.exists()) return;

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = config.getConfigurationSection("players");
        if (section == null) return;

        for (String key : section.getKeys(false)) {
            ConfigurationSection playerSection = section.getConfigurationSection(key);
            if (playerSection == null) continue;
            try {
                UUID uuid = UUID.fromString(key);
                String name = playerSection.getString("name", "Unknown");
                int wins = playerSection.getInt("wins", 0);
                int losses = playerSection.getInt("losses", 0);
                records.put(uuid, new PlayerRecord(name, wins, losses));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping invalid leaderboard entry '" + key + "'");
            }
        }
    }

    public void save() {
        YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerRecord> entry : records.entrySet()) {
            String path = "players." + entry.getKey();
            config.set(path + ".name", entry.getValue().getName());
            config.set(path + ".wins", entry.getValue().getWins());
            config.set(path + ".losses", entry.getValue().getLosses());
        }
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save leaderboard.yml: " + e.getMessage());
        }
    }

    public static class PlayerRecord {
        private String name;
        private int wins;
        private int losses;

        PlayerRecord(String name, int wins, int losses) {
            this.name = name;
            this.wins = wins;
            this.losses = losses;
        }

        public String getName() {
            return name;
        }

        public int getWins() {
            return wins;
        }

        public int getLosses() {
            return losses;
        }

        void setName(String name) {
            this.name = name;
        }

        void incrementWins() {
            wins++;
        }

        void incrementLosses() {
            losses++;
        }
    }
}
