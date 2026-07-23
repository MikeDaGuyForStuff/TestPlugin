package com.mikedaguy.magic;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.PlayerInventory;

/**
 * Enforces a controlled inventory for any player standing in the lobby world - currently
 * just empty, but this is the one place to change later if the lobby should hand out a
 * fixed kit instead. Applied on join and on every world change into the lobby (which also
 * covers teleporting back there after a duel, since that's a real cross-world teleport).
 *
 * Only clears carryable inventory (main/hotbar/offhand), not armor - a player's chosen
 * wizard robe is meant to stay visible in the lobby, and PlayerConnectionListener already
 * re-equips it on join, which would otherwise get immediately stripped by this listener.
 */
public class LobbyInventoryListener implements Listener {

    private final String lobbyWorldName;

    public LobbyInventoryListener(String lobbyWorldName) {
        this.lobbyWorldName = lobbyWorldName;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyIfInLobby(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        applyIfInLobby(event.getPlayer());
    }

    private void applyIfInLobby(Player player) {
        if (!player.getWorld().getName().equalsIgnoreCase(lobbyWorldName)) return;

        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setItemInOffHand(null);
    }
}
