package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class LightningRodSpell implements Spell {

    private static final double DAMAGE = 20.0;
    private static final double SELF_DAMAGE = 10.0;
    private static final double TARGET_RANGE = 15.0;

    private final DuelManager duelManager;
    private final Random random = new Random();

    public LightningRodSpell(DuelManager duelManager) {
        this.duelManager = duelManager;
    }

    @Override
    public String getId() {
        return "lightning";
    }

    @Override
    public double getManaCost() {
        return 10.0;
    }

    @Override
    public long getCooldownMillis() {
        return 3000L;
    }

    @Override
    public ItemStack createItem() {
        ItemStack staff = new ItemStack(Material.STICK);
        ItemMeta meta = staff.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§bLightning Rod Staff");
            List<String> lore = new ArrayList<>();
            lore.add("§7Summons a lightning bolt on whoever you're looking at!");
            lore.add("§cIf no one's in view, it may strike YOU instead.");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        World world = caster.getWorld();

        Entity targetEntity = caster.getTargetEntity((int) TARGET_RANGE);
        if (targetEntity instanceof Player target && !target.equals(caster)) {
            world.strikeLightningEffect(target.getLocation());
            duelManager.applyDamage(caster, target, DAMAGE);
            return;
        }

        Location targetBlock = caster.getTargetBlock(null, (int) TARGET_RANGE).getLocation();
        world.strikeLightningEffect(targetBlock);
        if (random.nextDouble() > 0.3) {
            casterData.takeDamage(SELF_DAMAGE);
            caster.sendMessage("§cYou were struck by your own lightning! Health: "
                    + (int) casterData.getCustomHealth() + "/" + (int) casterData.getMaxCustomHealth());
            if (casterData.getCustomHealth() <= 0) {
                caster.setHealth(0.0);
            }
        } else {
            caster.sendMessage("§aYou dodged the self-inflicted lightning damage!");
        }
    }
}
