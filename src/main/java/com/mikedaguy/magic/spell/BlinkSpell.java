package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

public class BlinkSpell implements Spell {

    private static final double MAX_DISTANCE = 16.0;
    private static final double STEP = 0.5;
    private static final int DASH_TICKS = 6;

    private final JavaPlugin plugin;

    public BlinkSpell(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getId() {
        return "blink";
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
        ItemStack staff = new ItemStack(Material.FEATHER);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§eBlink Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Dashes you a long distance forward.");
            lore.add("§6Costs 1 hit charge §7(land a hit to earn one).");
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

        caster.getWorld().spawnParticle(Particle.PORTAL, origin.clone().add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.5);
        caster.getWorld().playSound(origin, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.4f);
        caster.sendMessage("§eYou dash forward!");

        Location dashTarget = furthestSafe;
        Vector stepVector = dashTarget.toVector().subtract(origin.toVector()).multiply(1.0 / DASH_TICKS);

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                step++;
                if (step >= DASH_TICKS || !caster.isOnline()) {
                    if (caster.isOnline()) {
                        caster.teleport(dashTarget);
                        caster.getWorld().spawnParticle(Particle.REVERSE_PORTAL, dashTarget.clone().add(0, 1, 0),
                                30, 0.3, 0.5, 0.3, 0.5);
                        caster.getWorld().playSound(dashTarget, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.6f);
                    }
                    cancel();
                    return;
                }

                Location next = origin.clone().add(stepVector.clone().multiply(step));
                next.setYaw(origin.getYaw());
                next.setPitch(origin.getPitch());
                caster.teleport(next);
                caster.getWorld().spawnParticle(Particle.CLOUD, next.clone().add(0, 1, 0), 4, 0.15, 0.2, 0.15, 0.0);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
