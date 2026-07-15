package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.PlayerManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * Lets a player cast any known spell by pressing the swap-hands key (F by default)
 * to open a menu and clicking an icon, instead of needing the matching staff in hand.
 */
public class SpellMenu implements Listener {

    private static final String TITLE = "§8Spellbook - click to cast";

    private final PlayerManager playerManager;
    private final SpellManager spellManager;
    private final List<Spell> menuSlots;

    public SpellMenu(PlayerManager playerManager, SpellManager spellManager) {
        this.playerManager = playerManager;
        this.spellManager = spellManager;
        this.menuSlots = new ArrayList<>(spellManager.getSpells());
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        event.setCancelled(true);
        open(event.getPlayer());
    }

    public void open(Player player) {
        SpellMenuHolder holder = new SpellMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 9, TITLE);
        holder.setInventory(inventory);
        for (int i = 0; i < menuSlots.size() && i < inventory.getSize(); i++) {
            inventory.setItem(i, spellManager.createItem(menuSlots.get(i)));
        }
        player.openInventory(inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SpellMenuHolder)) return;
        event.setCancelled(true);

        if (!(event.getClickedInventory() != null && event.getClickedInventory().getHolder() instanceof SpellMenuHolder)) {
            return;
        }
        int slot = event.getSlot();
        if (slot < 0 || slot >= menuSlots.size()) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        Spell spell = menuSlots.get(slot);
        MagicPlayer magicPlayer = playerManager.getMagicPlayer(player);
        if (magicPlayer == null) {
            player.sendMessage("§cYour magic data could not be found. Please relog.");
            return;
        }

        player.closeInventory();
        spellManager.attemptCast(player, magicPlayer, spell);
    }
}
