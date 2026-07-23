package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class HealSpell implements Spell {

    private static final double HEAL_AMOUNT = 25.0;

    @Override
    public String getId() {
        return "heal";
    }

    @Override
    public int getHitCost() {
        return 1;
    }

    @Override
    public long getCooldownMillis() {
        return 1500L;
    }

    @Override
    public ItemStack createItem() {
        ItemStack staff = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§dHealing Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Restores 25 health to yourself.");
            lore.add("§6Costs 1 hit charge §7(land a hit to earn one).");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        casterData.setCustomHealth(casterData.getCustomHealth() + HEAL_AMOUNT);
        caster.sendMessage("§dYou feel a soothing warmth. Health: "
                + (int) casterData.getCustomHealth() + "/" + (int) casterData.getMaxCustomHealth());

        caster.getWorld().spawnParticle(Particle.HEART, caster.getLocation().add(0, 1, 0), 12, 0.5, 0.5, 0.5, 0.0);
        caster.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, caster.getLocation().add(0, 1, 0), 20, 0.5, 0.7, 0.5, 0.0);
        caster.getWorld().playSound(caster.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.8f);
    }
}
