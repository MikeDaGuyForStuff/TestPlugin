package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;

public class FireballSpell implements Spell {

    public static final double DAMAGE = 18.0;
    private static final double LAUNCH_SPEED = 1.5;

    private final JavaPlugin plugin;

    public FireballSpell(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getId() {
        return "fireball";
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
        ItemStack staff = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§6Fireball Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Launches a fireball at whoever you're aiming at.");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        SmallFireball fireball = caster.launchProjectile(SmallFireball.class,
                caster.getEyeLocation().getDirection().multiply(LAUNCH_SPEED));
        fireball.setIsIncendiary(false);
        fireball.setYield(0f);
        caster.sendMessage("§6You hurl a fireball!");
        caster.getWorld().playSound(caster.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1.0f, 0.8f);
        // Damage is applied on impact, not here - see SpellListener's ProjectileHitEvent handler.

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!fireball.isValid()) {
                    cancel();
                    return;
                }
                fireball.getWorld().spawnParticle(Particle.FLAME, fireball.getLocation(), 3, 0.05, 0.05, 0.05, 0.0);
                fireball.getWorld().spawnParticle(Particle.SMOKE, fireball.getLocation(), 1, 0.03, 0.03, 0.03, 0.0);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
