package com.mikedaguy.magic.spell;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Marker holder so InventoryClickEvent handlers can reliably identify the spell
 * menu GUI (vs. matching on title text, which is fragile across API versions).
 */
public class SpellMenuHolder implements InventoryHolder {

    private Inventory inventory;

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
