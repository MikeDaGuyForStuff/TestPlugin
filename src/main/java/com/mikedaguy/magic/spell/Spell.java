package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public interface Spell {

    String getId();

    double getManaCost();

    long getCooldownMillis();

    ItemStack createItem();

    void cast(Player caster, MagicPlayer casterData);
}
