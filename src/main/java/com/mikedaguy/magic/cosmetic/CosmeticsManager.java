package com.mikedaguy.magic.cosmetic;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Daily-chest cosmetics: right-clicking the physical chest (see spawnChest) rolls a random
 * cosmetic the player doesn't own yet, once per cooldown period. Rewards are lobby hats -
 * helmet-slot items wearing a custom resource-pack model, applied in the LOBBY only (the
 * lobby is model-free by design) and re-applied a tick after LobbyInventoryListener's
 * inventory wipe so they survive it.
 *
 * Cooldown behaviour: the period is configurable at runtime (/dailytime, persisted to
 * config.yml), and claim times are deliberately kept in memory only - so a server restart
 * gives everyone a fresh chest. Ownership and selections DO persist, in cosmetics.yml.
 */
public class CosmeticsManager implements Listener {

    /**
     * @param data "MATERIAL" for a plain vanilla item, or "MATERIAL:model_key" to wear a
     *             custom resource-pack model (magic:model_key).
     */
    public record Cosmetic(String id, String displayName, String data) {
    }

    private final JavaPlugin plugin;
    private final String lobbyWorld;
    private final File file;
    private final Random random = new Random();
    // Tags the physical daily-chest armor stands (right-click to claim).
    private final NamespacedKey chestKey;

    private final List<Cosmetic> pool = new ArrayList<>();
    private final Map<UUID, Set<String>> owned = new HashMap<>();
    private final Map<UUID, String> selectedHat = new HashMap<>();
    // In-memory only, by design: a server restart resets everyone's chest.
    private final Map<UUID, Long> lastClaimMillis = new HashMap<>();

    private long cooldownSeconds;

    // Runs the spin animation before the celebration; set by Magic.java. Falls back to an
    // instant celebrate when absent.
    private BiConsumer<Player, Cosmetic> spinner;

    public CosmeticsManager(JavaPlugin plugin, String lobbyWorld, long cooldownSeconds) {
        this.plugin = plugin;
        this.lobbyWorld = lobbyWorld;
        this.cooldownSeconds = cooldownSeconds;
        this.file = new File(plugin.getDataFolder(), "cosmetics.yml");
        this.chestKey = new NamespacedKey(plugin, "daily_chest");

        // The drop pool - custom 3D lobby hats.
        pool.add(new Cosmetic("royal_crown", "§6Royal Crown", "PAPER:hat_crown"));
        pool.add(new Cosmetic("wizard_cape", "§5I-Can't-Cape", "PAPER:hat_cape"));
        pool.add(new Cosmetic("wizard_visage", "§bWizard Visage", "PAPER:hat_wizard"));
    }

    public void setSpinner(BiConsumer<Player, Cosmetic> spinner) {
        this.spinner = spinner;
    }

    public List<Cosmetic> getPool() {
        return pool;
    }

    public Cosmetic byId(String id) {
        for (Cosmetic c : pool) {
            if (c.id().equals(id)) return c;
        }
        return null;
    }

    public boolean isOwned(Player player, Cosmetic cosmetic) {
        return owned.getOrDefault(player.getUniqueId(), Set.of()).contains(cosmetic.id());
    }

    public boolean isSelected(Player player, Cosmetic cosmetic) {
        return cosmetic.id().equals(selectedHat.get(player.getUniqueId()));
    }

    public long getCooldownSeconds() {
        return cooldownSeconds;
    }

    /**
     * Changes the wait between chests and persists it, so it survives restarts.
     */
    public void setCooldownSeconds(long seconds) {
        this.cooldownSeconds = Math.max(0, seconds);
        plugin.getConfig().set("daily-chest.cooldown-seconds", this.cooldownSeconds);
        plugin.saveConfig();
    }

    /**
     * Milliseconds until this player's next chest, or 0 if it's ready now.
     */
    public long getRemainingMillis(Player player) {
        Long last = lastClaimMillis.get(player.getUniqueId());
        if (last == null) return 0;
        long ready = last + cooldownSeconds * 1000L;
        return Math.max(0, ready - System.currentTimeMillis());
    }

    public boolean canClaim(Player player) {
        return getRemainingMillis(player) == 0;
    }

    /**
     * Human-readable countdown, e.g. "3h 12m" or "45s".
     */
    public static String formatDuration(long millis) {
        long totalSeconds = (millis + 999) / 1000;
        long days = totalSeconds / 86400;
        long hours = (totalSeconds % 86400) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0) sb.append(minutes).append("m ");
        if (seconds > 0 || sb.isEmpty()) sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    /**
     * The full claim flow: validates, secures the prize, then hands off to the spin
     * animation (celebration fires when the reel lands). The prize is awarded BEFORE the
     * animation so a relog mid-spin can't lose it.
     */
    public void startDaily(Player player) {
        if (!canClaim(player)) {
            player.sendMessage("§cThe chest is empty - next one in "
                    + formatDuration(getRemainingMillis(player)) + ".");
            return;
        }
        List<Cosmetic> unowned = new ArrayList<>();
        for (Cosmetic c : pool) {
            if (!isOwned(player, c)) unowned.add(c);
        }
        if (unowned.isEmpty()) {
            player.sendMessage("§6You already own every cosmetic - nothing left to win!");
            return;
        }
        Cosmetic prize = unowned.get(random.nextInt(unowned.size()));
        owned.computeIfAbsent(player.getUniqueId(), k -> new HashSet<>()).add(prize.id());
        lastClaimMillis.put(player.getUniqueId(), System.currentTimeMillis());
        save();

        if (spinner != null) {
            spinner.accept(player, prize);
        } else {
            celebrate(player, prize);
        }
    }

    /**
     * The win announcement - called by the spin GUI when the reel lands (or directly when
     * no spin animation is available).
     */
    public void celebrate(Player player, Cosmetic prize) {
        player.sendMessage("§6✦ The chest lands on... " + prize.displayName() + "§6!");
        player.sendMessage("§7Equip it with /cosmetics");
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
    }

    /**
     * Selects (or deselects, when already selected) an owned cosmetic; applies immediately
     * if the player is in the lobby.
     */
    public void select(Player player, Cosmetic cosmetic) {
        if (!isOwned(player, cosmetic)) {
            player.sendMessage("§cYou don't own that cosmetic yet - open the daily chest!");
            return;
        }
        if (cosmetic.id().equals(selectedHat.get(player.getUniqueId()))) {
            selectedHat.remove(player.getUniqueId());
            player.sendMessage("§7Unequipped " + cosmetic.displayName() + "§7.");
        } else {
            selectedHat.put(player.getUniqueId(), cosmetic.id());
            player.sendMessage("§aEquipped " + cosmetic.displayName() + "§a!");
        }
        save();
        applyHatLater(player);
    }

    /**
     * Builds the wearable/display item for a cosmetic: its material, plus the custom
     * resource-pack model when the data carries one ("MATERIAL:model_key").
     */
    public ItemStack createHatItem(Cosmetic cosmetic) {
        String[] parts = cosmetic.data().split(":", 2);
        ItemStack item = new ItemStack(Material.valueOf(parts[0]));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(cosmetic.displayName());
            if (parts.length > 1) {
                meta.setItemModel(new NamespacedKey("magic", parts[1]));
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private void applyHatLater(Player player) {
        // A tick later so it wins against LobbyInventoryListener's wipe on the same events.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || !player.getWorld().getName().equalsIgnoreCase(lobbyWorld)) return;
            String id = selectedHat.get(player.getUniqueId());
            Cosmetic hat = id != null ? byId(id) : null;
            player.getInventory().setHelmet(hat != null ? createHatItem(hat) : null);
        }, 2L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyHatLater(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        applyHatLater(event.getPlayer());
    }

    /**
     * Spawns the physical daily chest at the player's location: a tagged, protected armor
     * stand wearing a chest. Right-clicking it is THE way to open the daily reward. Purely
     * a placeholder look for now - once a BetterModel chest model exists (e.g. a lucky
     * Irish chest), it can be attached at this spot without changing the interaction.
     */
    public void spawnChest(Player player) {
        ArmorStand stand = player.getWorld().spawn(player.getLocation(), ArmorStand.class);
        stand.setInvulnerable(true);
        stand.setGravity(false);
        stand.setBasePlate(false);
        stand.setCustomName("§6§lDaily Chest §7(right-click!)");
        stand.setCustomNameVisible(true);
        stand.getEquipment().setHelmet(new ItemStack(Material.CHEST));
        stand.getPersistentDataContainer().set(chestKey, PersistentDataType.STRING, "chest");
        player.sendMessage("§aDaily chest placed! Right-clicking it opens the daily reward.");
    }

    /**
     * Removes tagged daily-chest stands within 20 blocks; returns how many were removed.
     */
    public int removeChestsNear(Player player) {
        int removed = 0;
        for (ArmorStand stand : player.getWorld().getNearbyEntitiesByType(
                ArmorStand.class, player.getLocation(), 20)) {
            if (stand.getPersistentDataContainer().has(chestKey, PersistentDataType.STRING)) {
                stand.remove();
                removed++;
            }
        }
        return removed;
    }

    @EventHandler
    public void onChestInteract(PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof ArmorStand stand)) return;
        if (!stand.getPersistentDataContainer().has(chestKey, PersistentDataType.STRING)) return;
        event.setCancelled(true);
        // Interact events fire once per hand - only act on the main hand so a single
        // right-click doesn't double-claim / double-message.
        if (event.getHand() != EquipmentSlot.HAND) return;
        startDaily(event.getPlayer());
    }

    @EventHandler
    public void onChestManipulate(PlayerArmorStandManipulateEvent event) {
        if (event.getRightClicked().getPersistentDataContainer().has(chestKey, PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChestDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof ArmorStand stand
                && stand.getPersistentDataContainer().has(chestKey, PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    public void load() {
        owned.clear();
        selectedHat.clear();
        lastClaimMillis.clear();
        if (!file.exists()) return;

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection players = config.getConfigurationSection("players");
        if (players == null) return;
        for (String key : players.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                owned.put(uuid, new HashSet<>(players.getStringList(key + ".owned")));
                String hat = players.getString(key + ".selected-hat");
                if (hat != null) selectedHat.put(uuid, hat);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping invalid cosmetics entry '" + key + "'");
            }
        }
    }

    public void save() {
        YamlConfiguration config = new YamlConfiguration();
        for (UUID uuid : owned.keySet()) {
            String base = "players." + uuid;
            config.set(base + ".owned", new ArrayList<>(owned.getOrDefault(uuid, Set.of())));
            config.set(base + ".selected-hat", selectedHat.get(uuid));
        }
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save cosmetics.yml: " + e.getMessage());
        }
    }
}
