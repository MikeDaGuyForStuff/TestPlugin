package com.mikedaguy.magic.spell;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.PlayerManager;
import com.mikedaguy.magic.duel.DuelManager;
import org.bukkit.Particle;
import org.bukkit.Sound;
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
import java.util.function.UnaryOperator;

public class SpellListener implements Listener {

    private final PlayerManager playerManager;
    private final SpellManager spellManager;
    private final DuelManager duelManager;
    private final AtomicBoolean treatZombiesAsPlayers;
    // Maps a BetterModel hitbox entity back to the player wearing the model (identity
    // function when BetterModel isn't installed) - see ModelHitBoxResolver.
    private final UnaryOperator<Entity> hitResolver;

    public SpellListener(PlayerManager playerManager, SpellManager spellManager, DuelManager duelManager,
                          AtomicBoolean treatZombiesAsPlayers, UnaryOperator<Entity> hitResolver) {
        this.playerManager = playerManager;
        this.spellManager = spellManager;
        this.duelManager = duelManager;
        this.treatZombiesAsPlayers = treatZombiesAsPlayers;
        this.hitResolver = hitResolver;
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

        Entity rawHit = event.getHitEntity();
        Entity hit = rawHit != null ? hitResolver.apply(rawHit) : null;

        // The caster's own model hitbox surrounds the caster, so a freshly launched fireball
        // collides with it immediately - let it pass through and keep flying instead of
        // exploding in the caster's face.
        if (hit != null && hit.equals(shooter)) {
            event.setCancelled(true);
            return;
        }

        fireball.getWorld().spawnParticle(Particle.EXPLOSION, fireball.getLocation(), 1);
        fireball.getWorld().spawnParticle(Particle.LAVA, fireball.getLocation(), 8, 0.2, 0.2, 0.2, 0.0);
        fireball.getWorld().playSound(fireball.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.3f);

        if (hit instanceof Player victim) {
            duelManager.applyDamage(shooter, victim, FireballSpell.DAMAGE);
        } else if (treatZombiesAsPlayers.get() && hit instanceof Zombie zombie) {
            // Lets solo testing hit something without needing a second real player online.
            zombie.damage(FireballSpell.DAMAGE, shooter);
            shooter.sendMessage("§6You hit the zombie for " + (int) FireballSpell.DAMAGE + "!");
            MagicPlayer shooterData = playerManager.getMagicPlayer(shooter);
            if (shooterData != null) {
                shooterData.addHitCharge();
                shooter.sendMessage("§6+1 hit charge! (§e" + shooterData.getHitCharges() + "§6)");
            }
        }
        fireball.remove();
    }
}
