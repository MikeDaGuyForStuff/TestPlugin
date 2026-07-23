package com.mikedaguy.magic;

import com.mikedaguy.magic.duel.DuelManager;
import com.mikedaguy.magic.duel.PlayerSnapshot;
import com.mikedaguy.magic.resourcepack.ResourcePackServer;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Join/quit bookkeeping. Deliberately does NOT apply any cosmetic model here: wizard
 * models are duel-only (attached by DuelManager when a round starts, cleared when it
 * ends), so players in the lobby always look like their normal selves.
 */
public class PlayerConnectionListener implements Listener {

    private final PlayerManager playerManager;
    private final DuelManager duelManager;
    private final ResourcePackServer resourcePackServer;

    public PlayerConnectionListener(PlayerManager playerManager, DuelManager duelManager,
                                     ResourcePackServer resourcePackServer) {
        this.playerManager = playerManager;
        this.duelManager = duelManager;
        this.resourcePackServer = resourcePackServer;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // In a real plugin, you'd load player data from storage here.
        // For now, we'll just add a new MagicPlayer with default values if they don't exist.
        if (playerManager.getMagicPlayer(player) == null) {
            playerManager.addMagicPlayer(player);
            player.sendMessage("§aWelcome! Your custom health has been initialized.");
        }

        // Everyone without the magic.build permission (granted to builders via LuckPerms)
        // plays in adventure mode and can't break/place blocks - casting spells is
        // unaffected since that's a right-click interaction. See AdventureEnforcer.
        if (!player.hasPermission(AdventureEnforcer.BUILD_PERMISSION)) {
            player.setGameMode(GameMode.ADVENTURE);
        }

        if (resourcePackServer != null) {
            resourcePackServer.applyTo(player);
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
