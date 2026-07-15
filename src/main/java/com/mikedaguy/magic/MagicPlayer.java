package com.mikedaguy.magic;

import org.bukkit.entity.Player;

public class MagicPlayer {

    private Player player;
    private double customHealth;
    private double maxCustomHealth;
    private double mana;
    private double maxMana;
    private long shieldExpiryMillis = 0L;
    private static final double SHIELD_DAMAGE_REDUCTION = 0.5;

    public MagicPlayer(Player player, double customHealth, double maxCustomHealth, double mana, double maxMana) {
        this.player = player;
        this.customHealth = customHealth;
        this.maxCustomHealth = maxCustomHealth;
        this.mana = mana;
        this.maxMana = maxMana;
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

    public void setMaxCustomHealth(double maxCustomHealth) {
        this.maxCustomHealth = maxCustomHealth;
        if (customHealth > maxCustomHealth) {
            customHealth = maxCustomHealth;
        }
    }

    public double getMana() {
        return mana;
    }

    public void setMana(double mana) {
        this.mana = Math.max(0, Math.min(mana, maxMana));
    }

    public double getMaxMana() {
        return maxMana;
    }

    public void setMaxMana(double maxMana) {
        this.maxMana = maxMana;
        if (mana > maxMana) {
            mana = maxMana;
        }
    }

    public void takeDamage(double amount) {
        this.customHealth -= amount;
        if (this.customHealth <= 0) {
            this.customHealth = 0;
            // Handle player death here if needed, or let Bukkit's damage system handle it
            // For now, we'll just set health to 0.
        }
    }

    public boolean consumeMana(double amount) {
        if (this.mana >= amount) {
            this.mana -= amount;
            return true;
        }
        return false;
    }

    public void regenerateMana(double amount) {
        this.mana = Math.min(this.mana + amount, this.maxMana);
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
        this.mana = this.maxMana;
        this.shieldExpiryMillis = 0L;
    }
}
