package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public interface Spell {

    String getId();

    /**
     * How many hit charges casting this costs. Charges are earned by landing spell hits on
     * an opponent; attack/defense spells cost 0 (cooldown-gated only), utility spells like
     * heal and blink cost charges so they must be earned mid-fight.
     */
    int getHitCost();

    long getCooldownMillis();

    ItemStack createItem();

    void cast(Player caster, MagicPlayer casterData);
}
