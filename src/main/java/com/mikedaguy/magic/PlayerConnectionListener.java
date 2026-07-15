package com.mikedaguy.magic;

import com.mikedaguy.magic.duel.DuelManager;
import com.mikedaguy.magic.duel.PlayerSnapshot;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class PlayerConnectionListener implements Listener {

    private final PlayerManager playerManager;
    private final DuelManager duelManager;

    public PlayerConnectionListener(PlayerManager playerManager, DuelManager duelManager) {
        this.playerManager = playerManager;
        this.duelManager = duelManager;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // In a real plugin, you'd load player data from storage here.
        // For now, we'll just add a new MagicPlayer with default values if they don't exist.
        if (playerManager.getMagicPlayer(player) == null) {
            playerManager.addMagicPlayer(player);
            player.sendMessage("§aWelcome! Your custom health and mana have been initialized.");
        }

        PlayerSnapshot snapshot = duelManager.consumeRejoinSnapshot(player.getUniqueId());
        if (snapshot != null) {
            snapshot.restoreInventoryAndState(player);
            player.teleport(snapshot.getLocation());
            player.sendMessage("§7You disconnected during a duel - your gear and location have been restored.");
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        // In a real plugin, you'd save player data to storage here.
        playerManager.removeMagicPlayer(player);
    }
}
