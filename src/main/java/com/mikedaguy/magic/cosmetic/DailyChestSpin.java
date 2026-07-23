package com.mikedaguy.magic.cosmetic;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The lucky-chest roulette: a case-opening reel that scrolls cosmetic icons across the
 * middle row, slows down, and lands the (pre-decided, already-secured) prize under the
 * pointer. Pure theater - the prize was awarded before the spin started, so closing the
 * GUI early or logging out loses nothing. Swappable later for something fancier without
 * touching the claim flow: anything given to CosmeticsManager#setSpinner works.
 */
public class DailyChestSpin implements Listener {

    private static final String TITLE = "§2✦ Lucky Daily Chest ✦";
    private static final int CENTER_SLOT = 13;
    private static final int REEL_LENGTH = 36;

    /** Marker holder so clicks in the spin GUI can be identified and cancelled. */
    public static class SpinHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final CosmeticsManager cosmetics;
    private final Random random = new Random();

    public DailyChestSpin(JavaPlugin plugin, CosmeticsManager cosmetics) {
        this.plugin = plugin;
        this.cosmetics = cosmetics;
    }

    public void start(Player player, CosmeticsManager.Cosmetic prize) {
        SpinHolder holder = new SpinHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE);
        holder.inventory = inv;

        ItemStack filler = pane(Material.GREEN_STAINED_GLASS_PANE, "§a☘");
        for (int i = 0; i < 27; i++) {
            if (i < 9 || i > 17) inv.setItem(i, filler);
        }
        inv.setItem(4, pane(Material.GOLD_BLOCK, "§6§l▼ WINNER ▼"));
        inv.setItem(22, pane(Material.GOLD_BLOCK, "§6§l▲ WINNER ▲"));

        // Build the reel: random icons, with the prize planted so the final shift puts it
        // exactly under the pointer (center of the visible 9-slot window).
        List<CosmeticsManager.Cosmetic> poolList = cosmetics.getPool();
        List<ItemStack> reel = new ArrayList<>();
        for (int i = 0; i < REEL_LENGTH; i++) {
            reel.add(cosmetics.createHatItem(poolList.get(random.nextInt(poolList.size()))));
        }
        int finalOffset = REEL_LENGTH - 9;
        reel.set(finalOffset + (CENTER_SLOT - 9), cosmetics.createHatItem(prize));

        player.openInventory(inv);
        shift(player, inv, reel, 0, finalOffset, prize);
    }

    private void shift(Player player, Inventory inv, List<ItemStack> reel, int offset,
                       int finalOffset, CosmeticsManager.Cosmetic prize) {
        // ease out: quick shifts early, dramatic crawl at the end
        long delay = offset == 0 ? 1L
                : offset < finalOffset - 12 ? 1L
                : offset < finalOffset - 6 ? 2L
                : offset < finalOffset - 3 ? 4L
                : 7L;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            for (int slot = 9; slot <= 17; slot++) {
                inv.setItem(slot, reel.get(offset + (slot - 9)));
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f,
                    0.8f + 1.2f * offset / finalOffset);

            if (offset >= finalOffset) {
                player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 1.0f);
                cosmetics.celebrate(player, prize);
                // linger a moment on the result, then close if they're still watching
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()
                            && player.getOpenInventory().getTopInventory().getHolder() instanceof SpinHolder) {
                        player.closeInventory();
                    }
                }, 50L);
                return;
            }
            shift(player, inv, reel, offset + 1, finalOffset, prize);
        }, delay);
    }

    private ItemStack pane(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof SpinHolder) {
            event.setCancelled(true);
        }
    }
}
