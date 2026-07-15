package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.Material;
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
    public double getManaCost() {
        return 20.0;
    }

    @Override
    public long getCooldownMillis() {
        return 8000L;
    }

    @Override
    public ItemStack createItem() {
        ItemStack staff = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§dHealing Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Restores 25 health to yourself.");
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
    }
}
