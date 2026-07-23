package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

public class LightningRodSpell implements Spell {

    private static final double DAMAGE = 20.0;
    private static final double TARGET_RANGE = 15.0;

    private final DuelManager duelManager;
    // Maps a BetterModel hitbox entity back to the player wearing the model (identity
    // function when BetterModel isn't installed) - see ModelHitBoxResolver.
    private final UnaryOperator<Entity> hitResolver;

    public LightningRodSpell(DuelManager duelManager, UnaryOperator<Entity> hitResolver) {
        this.duelManager = duelManager;
        this.hitResolver = hitResolver;
    }

    @Override
    public String getId() {
        return "lightning";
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
        ItemStack staff = new ItemStack(Material.STICK);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§bLightning Rod Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Summons a lightning bolt on whoever you're looking at!");
            lore.add("§7Strikes harmlessly if no one's in view.");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        World world = caster.getWorld();

        world.spawnParticle(Particle.ELECTRIC_SPARK, caster.getLocation().add(0, 1, 0), 15, 0.4, 0.5, 0.4, 0.02);
        world.playSound(caster.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.3f, 1.8f);

        // Manual ray trace instead of getTargetEntity so a hit on a BetterModel hitbox (the
        // armor stand sized to the wearer's model) counts as a hit on the wearer, and the
        // caster's own model hitbox - which surrounds the caster's eye - is skipped rather
        // than soaking up the trace.
        RayTraceResult ray = world.rayTraceEntities(caster.getEyeLocation(),
                caster.getEyeLocation().getDirection(), TARGET_RANGE,
                entity -> !hitResolver.apply(entity).equals(caster));
        Entity targetEntity = ray != null && ray.getHitEntity() != null
                ? hitResolver.apply(ray.getHitEntity()) : null;
        if (targetEntity instanceof Player target && !target.equals(caster)) {
            world.strikeLightningEffect(target.getLocation());
            duelManager.applyDamage(caster, target, DAMAGE);
            return;
        }

        Location targetBlock = caster.getTargetBlock(null, (int) TARGET_RANGE).getLocation();
        world.strikeLightningEffect(targetBlock);
        caster.sendMessage("§7No one's in view - the bolt strikes harmlessly.");
    }
}
