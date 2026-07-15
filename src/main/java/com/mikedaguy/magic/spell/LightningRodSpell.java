package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class LightningRodSpell implements Spell {

    private static final double DUEL_DAMAGE = 20.0;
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
            lore.add("§7Summons a lightning bolt on your duel opponent!");
            lore.add("§cOutside a duel it may strike YOU instead.");
            meta.setLore(lore);
            staff.setItemMeta(meta);
        }
        return staff;
    }

    @Override
    public void cast(Player caster, MagicPlayer casterData) {
        World world = caster.getWorld();

        if (duelManager.isDueling(caster)) {
            Player opponent = duelManager.getOpponent(caster);
            if (opponent == null || !opponent.getWorld().equals(world)) {
                caster.sendMessage("§cNo valid opponent found!");
                return;
            }
            if (opponent.getLocation().distance(caster.getLocation()) > TARGET_RANGE) {
                caster.sendMessage("§cYour opponent is out of range!");
                return;
            }
            world.strikeLightningEffect(opponent.getLocation());
            duelManager.applyDamage(caster, opponent, DUEL_DAMAGE);
        } else {
            Location target = caster.getTargetBlock(null, (int) TARGET_RANGE).getLocation();
            world.strikeLightningEffect(target);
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
}
