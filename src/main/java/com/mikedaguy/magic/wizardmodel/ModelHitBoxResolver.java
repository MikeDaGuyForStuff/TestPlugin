package com.mikedaguy.magic.wizardmodel;

import kr.toxicity.model.api.nms.HitBox;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;

import java.util.function.UnaryOperator;

/**
 * Resolves a BetterModel hitbox entity back to the entity wearing the model.
 *
 * BetterModel auto-spawns invisible armor-stand hitbox entities for any model bone group
 * tagged "hitbox", sized to the model rather than to the wearer's real (much smaller,
 * invisible) player hitbox. Projectiles and ray traces therefore collide with those armor
 * stands, not with the player - their Bukkit wrappers implement the HitBox interface, whose
 * source() exposes the wearer. Anything that isn't a model hitbox passes through unchanged,
 * so callers can apply this unconditionally to whatever entity an event handed them.
 *
 * Kept in its own class (like WizardModelManager) so BetterModel's API classes are only
 * ever loaded when Magic.java has confirmed the plugin is installed - spell code receives
 * this as a plain UnaryOperator and stays loadable without BetterModel.
 */
public class ModelHitBoxResolver implements UnaryOperator<Entity> {

    @Override
    public Entity apply(Entity entity) {
        if (entity instanceof HitBox hitBox) {
            Entity source = Bukkit.getEntity(hitBox.source().uuid());
            return source != null ? source : entity;
        }
        return entity;
    }
}
