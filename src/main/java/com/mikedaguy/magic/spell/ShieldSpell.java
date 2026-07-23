package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class ShieldSpell implements Spell {

    private static final long DURATION_MILLIS = 5000L;

    @Override
    public String getId() {
        return "shield";
    }

    @Override
    public int getHitCost() {
        return 0;
    }

    @Override
    public long getCooldownMillis() {
        return 1500L;
    }

    @Override
    public ItemStack createItem() {
        ItemStack staff = new ItemStack(Material.PRISMARINE_SHARD);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§bShield Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Halves incoming spell damage for 5 seconds.");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        casterData.applyShield(DURATION_MILLIS);
        caster.sendMessage("§9A shimmering shield surrounds you for 5 seconds, halving incoming spell damage!");

        Location center = caster.getLocation();
        int points = 24;
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = Math.cos(angle) * 1.2;
            double z = Math.sin(angle) * 1.2;
            Location point = center.clone().add(x, 1.0, z);
            caster.getWorld().spawnParticle(Particle.ENCHANT, point, 1, 0.0, 0.0, 0.0, 0.0);
        }
        caster.getWorld().playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.6f);
    }
}
