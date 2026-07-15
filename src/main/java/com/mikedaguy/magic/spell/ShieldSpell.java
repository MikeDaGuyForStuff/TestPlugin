package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.Material;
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
    public double getManaCost() {
        return 25.0;
    }

    @Override
    public long getCooldownMillis() {
        return 15000L;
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
    }
}
