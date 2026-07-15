package com.mikedaguy.magic;

import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class PlayerManager {

    private final Map<UUID, MagicPlayer> magicPlayers = new HashMap<>();

    public MagicPlayer getMagicPlayer(Player player) {
        return magicPlayers.get(player.getUniqueId());
    }

    public void addMagicPlayer(Player player) {
        // Default values for new players
        double defaultHealth = 100.0;
        double defaultMana = 50.0;
        magicPlayers.put(player.getUniqueId(), new MagicPlayer(player, defaultHealth, defaultHealth, defaultMana, defaultMana));
    }

    public void removeMagicPlayer(Player player) {
        magicPlayers.remove(player.getUniqueId());
    }

    // In a real plugin, you'd add methods here to save/load player data to/from a file or database.
}
