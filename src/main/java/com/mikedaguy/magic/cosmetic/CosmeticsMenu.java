package com.mikedaguy.magic.cosmetic;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The /cosmetics GUI: owned hats show as the real wearable item (custom model and all) and
 * can be clicked to equip/unequip; locked ones show as anonymous gray panes. The bottom
 * chest slot is a status reminder only - claiming happens by right-clicking the physical
 * daily chest in the world.
 */
public class CosmeticsMenu implements Listener {

    private static final String TITLE = "§8Cosmetics";
    private static final int CHEST_SLOT = 22;

    private final CosmeticsManager cosmetics;

    public CosmeticsMenu(CosmeticsManager cosmetics) {
        this.cosmetics = cosmetics;
    }

    /**
     * The single source of truth for which GUI slot each cosmetic occupies - used by both
     * rendering and click handling so they can never disagree.
     */
    private Map<Integer, CosmeticsManager.Cosmetic> slotLayout() {
        Map<Integer, CosmeticsManager.Cosmetic> layout = new LinkedHashMap<>();
        int slot = 0;
        for (CosmeticsManager.Cosmetic cosmetic : cosmetics.getPool()) {
            if (slot < 18) {
                layout.put(slot++, cosmetic);
            }
        }
        return layout;
    }

    public void open(Player player) {
        CosmeticsMenuHolder holder = new CosmeticsMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 27, TITLE);
        holder.setInventory(inventory);

        for (Map.Entry<Integer, CosmeticsManager.Cosmetic> entry : slotLayout().entrySet()) {
            inventory.setItem(entry.getKey(), buildIcon(player, entry.getValue()));
        }

        ItemStack chest = new ItemStack(Material.CHEST);
        ItemMeta meta = chest.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§6Daily Chest");
            List<String> lore = new ArrayList<>();
            if (cosmetics.canClaim(player)) {
                lore.add("§aA reward is waiting - find the daily");
                lore.add("§achest in the lobby and right-click it!");
            } else {
                lore.add("§cAlready opened - next chest in");
                lore.add("§c" + CosmeticsManager.formatDuration(cosmetics.getRemainingMillis(player)) + ".");
            }
            meta.setLore(lore);
            chest.setItemMeta(meta);
        }
        inventory.setItem(CHEST_SLOT, chest);

        player.openInventory(inventory);
    }

    private ItemStack buildIcon(Player player, CosmeticsManager.Cosmetic cosmetic) {
        boolean ownedByPlayer = cosmetics.isOwned(player, cosmetic);
        // Owned hats show as the actual wearable item (custom model included) so the GUI
        // previews the real look; locked ones stay as anonymous gray panes.
        ItemStack item = ownedByPlayer
                ? cosmetics.createHatItem(cosmetic)
                : new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(cosmetic.displayName());
            List<String> lore = new ArrayList<>();
            lore.add("§7Lobby hat");
            if (!ownedByPlayer) {
                lore.add("§8Locked - win it from the daily chest");
            } else if (cosmetics.isSelected(player, cosmetic)) {
                lore.add("§aSELECTED §7- click to unequip");
            } else {
                lore.add("§eClick to equip");
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CosmeticsMenuHolder)) return;
        event.setCancelled(true);

        if (!(event.getClickedInventory() != null
                && event.getClickedInventory().getHolder() instanceof CosmeticsMenuHolder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) return;

        CosmeticsManager.Cosmetic cosmetic = slotLayout().get(event.getSlot());
        if (cosmetic != null && cosmetics.isOwned(player, cosmetic)) {
            cosmetics.select(player, cosmetic);
            open(player);
        }
    }
}
