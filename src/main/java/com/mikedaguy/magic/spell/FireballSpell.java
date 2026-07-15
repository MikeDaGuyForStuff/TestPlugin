package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class FireballSpell implements Spell {

    public static final double DAMAGE = 18.0;
    private static final double LAUNCH_SPEED = 1.5;

    private final DuelManager duelManager;

    public FireballSpell(DuelManager duelManager) {
        this.duelManager = duelManager;
    }

    @Override
    public String getId() {
        return "fireball";
    }

    @Override
    public double getManaCost() {
        return 15.0;
    }

    @Override
    public long getCooldownMillis() {
        return 4000L;
    }

    @Override
    public ItemStack createItem() {
        ItemStack staff = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§6Fireball Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Launches a fireball at your duel opponent.");
            lore.add("§7Only harms players you're currently dueling.");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        if (!duelManager.isDueling(caster)) {
            caster.sendMessage("§cYou can only use the Fireball Staff while dueling.");
            return;
        }
        SmallFireball fireball = caster.launchProjectile(SmallFireball.class,
                caster.getEyeLocation().getDirection().multiply(LAUNCH_SPEED));
        fireball.setIsIncendiary(false);
        fireball.setYield(0f);
        caster.sendMessage("§6You hurl a fireball!");
        // Damage is applied on impact, not here - see SpellListener's ProjectileHitEvent handler.
    }
}
