package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.NamespacedKey;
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

public class SpellManager {

    private final NamespacedKey spellIdKey;
    private final Map<String, Spell> spellsById = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    public SpellManager(JavaPlugin plugin) {
        this.spellIdKey = new NamespacedKey(plugin, "spell_id");
        register(new HealSpell());
        register(new BlinkSpell());
        register(new ShieldSpell());
    }

    /**
     * Registers spells that need to deal damage to a duel opponent. Split out from the
     * constructor because DuelManager itself depends on this SpellManager to build kits,
     * so it must be constructed first and wired in afterwards.
     */
    public void registerCombatSpells(DuelManager duelManager) {
        register(new LightningRodSpell(duelManager));
        register(new FireballSpell(duelManager));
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

    public ItemStack createItem(Spell spell) {
        ItemStack item = spell.createItem();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(spellIdKey, PersistentDataType.STRING, spell.getId());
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
}
