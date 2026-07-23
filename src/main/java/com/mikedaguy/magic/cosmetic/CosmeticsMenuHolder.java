package com.mikedaguy.magic.cosmetic;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Marker holder so InventoryClickEvent handlers can reliably identify the cosmetics
 * GUI (vs. matching on title text) - same convention as RobeMenuHolder/SpellMenuHolder.
 */
public class CosmeticsMenuHolder implements InventoryHolder {

    private Inventory inventory;

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
