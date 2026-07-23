package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

public class SpellManager {

    private final JavaPlugin plugin;
    private final NamespacedKey spellIdKey;
    private final Map<String, Spell> spellsById = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    // Notified on every successful cast (with the spell, so listeners can exclude specific
    // ones) - lets Magic.java trigger the wizard model's "cast" animation without this
    // class knowing anything about BetterModel.
    private BiConsumer<Player, Spell> castListener;
    // Wired in registerCombatSpells - used to lock casting once a duel round is decided.
    private DuelManager duelManager;

    public void onCast(BiConsumer<Player, Spell> listener) {
        this.castListener = listener;
    }

    public SpellManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.spellIdKey = new NamespacedKey(plugin, "spell_id");
        register(new HealSpell());
        register(new BlinkSpell(plugin));
        register(new ShieldSpell());
    }

    /**
     * Registers spells that need to deal damage to a duel opponent. Split out from the
     * constructor because DuelManager itself depends on this SpellManager to build kits,
     * so it must be constructed first and wired in afterwards. The hit resolver maps
     * BetterModel hitbox entities back to the player wearing the model (identity when
     * BetterModel isn't installed).
     */
    public void registerCombatSpells(DuelManager duelManager, UnaryOperator<Entity> hitResolver) {
        this.duelManager = duelManager;
        register(new LightningRodSpell(duelManager, hitResolver));
        register(new FireballSpell(plugin));
    }

    private void register(Spell spell) {
        spellsById.put(spell.getId(), spell);
    }

    public Spell getSpell(String id) {
        return id != null ? spellsById.get(id) : null;
    }

    public Collection<Spell> getSpells() {
        return spellsById.values();
    }

    /**
     * Builds the given spell's item, tagged with its spell id and pointed at a
     * "<plugin namespace>:<spell id>" item model so a resource pack can supply a
     * custom Blockbench-exported model without any CustomModelData bookkeeping -
     * e.g. drop a model at assets/magic/models/item/lightning.json and it's picked up.
     */
    public ItemStack createItem(Spell spell) {
        ItemStack item = spell.createItem();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(spellIdKey, PersistentDataType.STRING, spell.getId());
            meta.setItemModel(new NamespacedKey(plugin, spell.getId()));
            item.setItemMeta(meta);
        }
        return item;
    }

    public String getSpellId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        return meta.getPersistentDataContainer().get(spellIdKey, PersistentDataType.STRING);
    }

    public boolean isOnCooldown(Player player, Spell spell) {
        return getRemainingCooldownMillis(player, spell) > 0;
    }

    public long getRemainingCooldownSeconds(Player player, Spell spell) {
        return (getRemainingCooldownMillis(player, spell) + 999) / 1000;
    }

    private long getRemainingCooldownMillis(Player player, Spell spell) {
        Map<String, Long> map = cooldowns.get(player.getUniqueId());
        if (map == null) return 0;
        Long readyAt = map.get(spell.getId());
        if (readyAt == null) return 0;
        return Math.max(0, readyAt - System.currentTimeMillis());
    }

    public void setCooldown(Player player, Spell spell) {
        cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>())
                .put(spell.getId(), System.currentTimeMillis() + spell.getCooldownMillis());
    }

    public void clearCooldowns(Player player) {
        cooldowns.remove(player.getUniqueId());
    }

    /**
     * Shared cooldown/hit-charge check-and-cast path used by both the physical staff items
     * (SpellListener) and the button-press spell menu (SpellMenu), so casting behaves
     * identically regardless of how it was triggered. Attack/defense spells cost nothing
     * (the short per-spell cooldown is the only gate); utility spells spend hit charges
     * earned by landing spell hits on an opponent.
     */
    public boolean attemptCast(Player player, MagicPlayer magicPlayer, Spell spell) {
        if (duelManager != null && duelManager.isCastingLocked(player)) {
            player.sendMessage("§cThe duel is over - spells are disabled.");
            return false;
        }
        if (isOnCooldown(player, spell)) {
            player.sendMessage("§cThat spell is on cooldown for " + getRemainingCooldownSeconds(player, spell) + "s.");
            return false;
        }
        if (spell.getHitCost() > 0 && !magicPlayer.consumeHitCharges(spell.getHitCost())) {
            player.sendMessage("§cYou need " + spell.getHitCost() + " hit charge"
                    + (spell.getHitCost() == 1 ? "" : "s") + " - land a hit on your opponent first! (§6"
                    + magicPlayer.getHitCharges() + "§c)");
            return false;
        }
        setCooldown(player, spell);
        player.swingMainHand();
        if (castListener != null) {
            castListener.accept(player, spell);
        }
        spell.cast(player, magicPlayer);
        return true;
    }
}
