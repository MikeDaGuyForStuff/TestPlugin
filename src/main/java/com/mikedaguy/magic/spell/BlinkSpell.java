package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

public class BlinkSpell implements Spell {

    private static final double MAX_DISTANCE = 8.0;
    private static final double STEP = 0.5;

    @Override
    public String getId() {
        return "blink";
    }

    @Override
    public double getManaCost() {
        return 12.0;
    }

    @Override
    public long getCooldownMillis() {
        return 6000L;
    }

    @Override
    public ItemStack createItem() {
        ItemStack staff = new ItemStack(Material.FEATHER);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§eBlink Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Teleports you a short distance forward.");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        Location origin = caster.getLocation();
        Vector direction = origin.getDirection().setY(0);
        if (direction.lengthSquared() < 1.0E-4) {
            caster.sendMessage("§cCan't blink that direction.");
            return;
        }
        direction.normalize();

        Location furthestSafe = origin.clone();
        for (double travelled = STEP; travelled <= MAX_DISTANCE; travelled += STEP) {
            Location point = origin.clone().add(direction.clone().multiply(travelled));
            boolean feetBlocked = point.getBlock().getType().isSolid();
            boolean headBlocked = point.clone().add(0, 1, 0).getBlock().getType().isSolid();
            if (feetBlocked || headBlocked) {
                break;
            }
            point.setYaw(origin.getYaw());
            point.setPitch(origin.getPitch());
            furthestSafe = point;
        }

        caster.teleport(furthestSafe);
        caster.sendMessage("§eYou blink forward!");
    }
}
