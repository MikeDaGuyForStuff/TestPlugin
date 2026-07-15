package com.mikedaguy.magic.duel;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Captures a player's state before entering a duel so it can be restored afterwards.
 */
public class PlayerSnapshot {

    private final Location location;
    private final ItemStack[] contents;
    private final ItemStack[] armor;
    private final ItemStack offHand;
    private final GameMode gameMode;
    private final float exp;
    private final int level;

    private PlayerSnapshot(Location location, ItemStack[] contents, ItemStack[] armor, ItemStack offHand,
                            GameMode gameMode, float exp, int level) {
        this.location = location;
        this.contents = contents;
        this.armor = armor;
        this.offHand = offHand;
        this.gameMode = gameMode;
        this.exp = exp;
        this.level = level;
    }

    public static PlayerSnapshot capture(Player player) {
        PlayerInventory inv = player.getInventory();
        return new PlayerSnapshot(
                player.getLocation().clone(),
                cloneArray(inv.getContents()),
                cloneArray(inv.getArmorContents()),
                inv.getItemInOffHand().clone(),
                player.getGameMode(),
                player.getExp(),
                player.getLevel()
        );
    }

    private static ItemStack[] cloneArray(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] != null ? source[i].clone() : null;
        }
        return copy;
    }

    public Location getLocation() {
        return location;
    }

    public void restoreInventoryAndState(Player player) {
        PlayerInventory inv = player.getInventory();
        inv.clear();
        inv.setContents(contents);
        inv.setArmorContents(armor);
        inv.setItemInOffHand(offHand);
        player.setGameMode(gameMode);
        player.setExp(exp);
        player.setLevel(level);
    }
}
