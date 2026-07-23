package com.mikedaguy.magic;

import org.bukkit.entity.Player;

public class MagicPlayer {

    private Player player;
    private double customHealth;
    private double maxCustomHealth;
    // Earned by landing spell hits on an opponent (see DuelManager#applyDamage), spent to
    // cast utility spells like heal and blink. Replaces the old passive mana system:
    // attack/defense spells are free (cooldown-gated only), utility casts must be earned.
    private int hitCharges = 0;
    private long shieldExpiryMillis = 0L;
    private static final double SHIELD_DAMAGE_REDUCTION = 0.5;

    public MagicPlayer(Player player, double customHealth, double maxCustomHealth) {
        this.player = player;
        this.customHealth = customHealth;
        this.maxCustomHealth = maxCustomHealth;
    }

    public Player getPlayer() {
        return player;
    }

    public double getCustomHealth() {
        return customHealth;
    }

    public void setCustomHealth(double customHealth) {
        this.customHealth = Math.max(0, Math.min(customHealth, maxCustomHealth));
    }

    public double getMaxCustomHealth() {
        return maxCustomHealth;
    }

    public int getHitCharges() {
        return hitCharges;
    }

    public void setHitCharges(int hitCharges) {
        this.hitCharges = Math.max(0, hitCharges);
    }

    public void addHitCharge() {
        this.hitCharges++;
    }

    /**
     * Spends the given number of hit charges. Returns false (spending nothing) if the
     * player hasn't earned enough yet.
     */
    public boolean consumeHitCharges(int amount) {
        if (this.hitCharges >= amount) {
            this.hitCharges -= amount;
            return true;
        }
        return false;
    }

    private void takeDamage(double amount) {
        this.customHealth = Math.max(0, this.customHealth - amount);
    }

    public void applyShield(long durationMillis) {
        this.shieldExpiryMillis = System.currentTimeMillis() + durationMillis;
    }

    public boolean isShielded() {
        return System.currentTimeMillis() < shieldExpiryMillis;
    }

    /**
     * Applies incoming damage, reduced by an active shield if present.
     * Returns the actual amount of damage dealt after reduction.
     */
    public double applyIncomingDamage(double amount) {
        double actual = isShielded() ? amount * SHIELD_DAMAGE_REDUCTION : amount;
        takeDamage(actual);
        return actual;
    }

    public void resetForDuel() {
        this.customHealth = this.maxCustomHealth;
        this.hitCharges = 0;
        this.shieldExpiryMillis = 0L;
    }
}
