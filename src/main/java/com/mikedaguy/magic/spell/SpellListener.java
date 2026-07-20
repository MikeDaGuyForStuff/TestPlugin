package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.PlayerManager;
import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.atomic.AtomicBoolean;

public class SpellListener implements Listener {

    private final PlayerManager playerManager;
    private final SpellManager spellManager;
    private final DuelManager duelManager;
    private final AtomicBoolean treatZombiesAsPlayers;

    public SpellListener(PlayerManager playerManager, SpellManager spellManager, DuelManager duelManager,
                          AtomicBoolean treatZombiesAsPlayers) {
        this.playerManager = playerManager;
        this.spellManager = spellManager;
        this.duelManager = duelManager;
        this.treatZombiesAsPlayers = treatZombiesAsPlayers;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        String spellId = spellManager.getSpellId(item);
        if (spellId == null) return;

        event.setCancelled(true);

        Spell spell = spellManager.getSpell(spellId);
        if (spell == null) return;

        MagicPlayer magicPlayer = playerManager.getMagicPlayer(player);
        if (magicPlayer == null) {
            player.sendMessage("§cYour magic data could not be found. Please relog.");
            return;
        }

        spellManager.attemptCast(player, magicPlayer, spell);
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof SmallFireball fireball)) return;
        if (!(fireball.getShooter() instanceof Player shooter)) return;

        Entity hit = event.getHitEntity();
        if (hit instanceof Player victim && !victim.equals(shooter)) {
            duelManager.applyDamage(shooter, victim, FireballSpell.DAMAGE);
        } else if (treatZombiesAsPlayers.get() && hit instanceof Zombie zombie) {
            // Lets solo testing hit something without needing a second real player online.
            zombie.damage(FireballSpell.DAMAGE, shooter);
            shooter.sendMessage("§6You hit the zombie for " + (int) FireballSpell.DAMAGE + "!");
        }
        fireball.remove();
    }
}
