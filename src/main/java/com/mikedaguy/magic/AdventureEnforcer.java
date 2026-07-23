package com.mikedaguy.magic;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * One permission is the whole switch: players WITHOUT "magic.build" are kept in adventure
 * mode (join is handled by PlayerConnectionListener; this covers respawns and world
 * changes) and have block breaking/placing cancelled outright, so the world is
 * right-click-only for them (NPCs, chests, spell casting). Players WITH "magic.build" -
 * granted via LuckPerms (/lp user <name> permission set magic.build true) - are exempt
 * from all of it: they build freely and keep whatever gamemode they like. Nobody has the
 * permission by default, ops included.
 */
public class AdventureEnforcer implements Listener {

    public static final String BUILD_PERMISSION = "magic.build";

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        enforce(event.getPlayer());
    }

    @EventHandler
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        enforce(event.getPlayer());
    }

    private void enforce(Player player) {
        if (!player.hasPermission(BUILD_PERMISSION) && player.getGameMode() != GameMode.ADVENTURE
                && player.getGameMode() != GameMode.SPECTATOR) {
            // Spectator is left alone - the duel system parks defeated players there
            // briefly before restoring them.
            player.setGameMode(GameMode.ADVENTURE);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (!event.getPlayer().hasPermission(BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!event.getPlayer().hasPermission(BUILD_PERMISSION)) {
            event.setCancelled(true);
        }
    }
}
