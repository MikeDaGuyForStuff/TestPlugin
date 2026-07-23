package com.mikedaguy.magic.wizardmodel;

import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.data.renderer.ModelRenderer;
import kr.toxicity.model.api.platform.PlatformPlayer;
import kr.toxicity.model.api.tracker.EntityHideOption;
import kr.toxicity.model.api.tracker.EntityTracker;
import kr.toxicity.model.api.tracker.EntityTrackerRegistry;
import kr.toxicity.model.api.tracker.TrackerModifier;
import kr.toxicity.model.api.tracker.TrackerUpdateAction;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Attaches BetterModel custom models (imported from Blockbench into BetterModel's own models
 * folder, referenced here by name) in place of a player's real appearance: hides the real
 * player render and spawns a tracker that automatically follows the player's position and
 * rotation - no manual per-tick syncing needed, BetterModel handles that internally.
 *
 * Supports several independent named "slots" per player (e.g. a full-body form, a robe, a
 * cloak layered on top of it) so more than one model can be attached to the same player at
 * once, each swappable without disturbing the others.
 *
 * Only ever constructed by Magic.java after confirming the BetterModel plugin is actually
 * present and enabled (see Magic#onEnable), so this class - and its hard compile-time
 * reference to BetterModel's API - is never touched if BetterModel isn't installed.
 */
public class WizardModelManager implements Listener {

    // How often the equipment spoof is re-asserted. Vanilla re-broadcasts real equipment
    // on various triggers (viewers coming into range, damage, inventory syncs), so a short
    // repeating task keeps the floating item reliably hidden without packet interception.
    private static final long EQUIPMENT_SPOOF_PERIOD_TICKS = 10L;

    // How often stray models are swept up (see the sweep in the constructor).
    private static final long STRAY_MODEL_SWEEP_TICKS = 40L;

    private final JavaPlugin plugin;
    private final String lobbyWorld;
    private final Map<UUID, Map<String, EntityTracker>> activeTrackers = new HashMap<>();
    // Tells whether a player is legitimately mid-duel; wired by Magic.java. Models are
    // duel-only, so anyone NOT dueling must not be wearing one.
    private Predicate<Player> duelChecker = player -> false;

    public WizardModelManager(JavaPlugin plugin, String lobbyWorld) {
        this.plugin = plugin;
        this.lobbyWorld = lobbyWorld;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (UUID uuid : activeTrackers.keySet()) {
                Player wearer = Bukkit.getPlayer(uuid);
                if (wearer != null && wearer.isOnline()) {
                    hideHeldItemFromOthers(wearer);
                }
            }
        }, EQUIPMENT_SPOOF_PERIOD_TICKS, EQUIPMENT_SPOOF_PERIOD_TICKS);

        // Safety net: models are duel-only, so anyone not in a duel gets stripped. This
        // catches every way a model can outlive its round - a duelist quitting mid-duel
        // (finishDuel skips offline players, and BetterModel re-spawns saved trackers on
        // rejoin), an op teleporting out, or any cleanup path that ever fails - without
        // depending on world names or event ordering.
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (duelChecker.test(player)) continue;
                boolean tracked = activeTrackers.containsKey(player.getUniqueId());
                EntityTrackerRegistry registry = EntityTrackerRegistry.registry(player.getUniqueId());
                boolean restored = registry != null && !registry.isClosed();
                if (!tracked && !restored) continue;
                clearAll(player);
                closeRegistry(player);
            }
        }, STRAY_MODEL_SWEEP_TICKS, STRAY_MODEL_SWEEP_TICKS);
    }

    public void setDuelChecker(Predicate<Player> duelChecker) {
        this.duelChecker = duelChecker;
    }

    /**
     * Tells every OTHER player that this wearer's hands are empty, so the vanilla floating
     * held item doesn't render next to the model (whose ri_/li_ item bone shows the item
     * instead). Purely visual per-viewer packets - the wearer's own client and the real
     * inventory are never touched, so casting and hotbar rendering stay fully intact.
     */
    private void hideHeldItemFromOthers(Player wearer) {
        ItemStack air = new ItemStack(Material.AIR);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(wearer) || !viewer.getWorld().equals(wearer.getWorld())) continue;
            viewer.sendEquipmentChange(wearer, EquipmentSlot.HAND, air);
            viewer.sendEquipmentChange(wearer, EquipmentSlot.OFF_HAND, air);
        }
    }

    /**
     * Undoes hideHeldItemFromOthers once the wearer's models are gone: re-sends their real
     * held items to every viewer.
     */
    private void restoreHeldItemToOthers(Player wearer) {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(wearer) || !viewer.getWorld().equals(wearer.getWorld())) continue;
            viewer.sendEquipmentChange(wearer, EquipmentSlot.HAND, wearer.getInventory().getItemInMainHand());
            viewer.sendEquipmentChange(wearer, EquipmentSlot.OFF_HAND, wearer.getInventory().getItemInOffHand());
        }
    }

    /**
     * Attaches the named model to the given slot, replacing whatever was there before, and
     * hides the real player's appearance the same way for every slot. Returns false (and
     * messages the player) if the model isn't registered yet - e.g. it hasn't been imported
     * into BetterModel's models folder, or the name is wrong - or if BetterModel hasn't
     * finished registering this player yet (can happen if called right on join; try again a
     * tick later).
     */
    public boolean setModel(Player player, String slot, String modelName) {
        ModelRenderer renderer = BetterModel.modelOrNull(modelName);
        if (renderer == null) {
            player.sendMessage("§cNo model named '" + modelName + "' is registered in BetterModel yet.");
            return false;
        }

        PlatformPlayer platformPlayer = BetterModel.platform().adapter().player(player.getUniqueId());
        if (platformPlayer == null) {
            player.sendMessage("§cCouldn't resolve your BetterModel player handle. Try again in a moment.");
            return false;
        }

        clear(player, slot);

        // Configured inside the creation callback, not after create() returns: the tracker
        // spawns itself to everyone already in range (including the wearer) as part of
        // creation, so hiding/unmarking afterward would be a beat too late for anyone
        // standing right there - namely the wearer themselves.
        EntityTracker tracker;
        try {
            tracker = renderer.create(platformPlayer, TrackerModifier.DEFAULT, created -> {
                // (equipment, fire, visibility, glowing) - only hide the real player's
                // rendering. Equipment hiding is deliberately NOT delegated to BetterModel:
                // its packet interception has no self-exclusion, so it poisons the wearer's
                // own client (held items vanish / stop registering casts). Instead the
                // floating held item is hidden from OTHER viewers only, via per-viewer
                // equipment spoofing - see hideHeldItemFromOthers().
                created.hideOption(new EntityHideOption(false, false, true, false));
                // Hide the model from its own wearer (per-player suppression - Tracker.hide is
                // consulted on every spawn attempt, unlike unmarkPlayerForSpawn which only
                // trims an auxiliary allowlist and doesn't stop range-based spawning), so the
                // wearer sees through their own model instead of staring at its inside -
                // everyone else still sees it normally.
                created.hide(platformPlayer);
            });
        } catch (RuntimeException e) {
            // A malformed model (bad bone tree, duplicate bone names, ...) throws here.
            // Contain it so a broken model degrades to "no model shown" instead of blowing
            // up the caller mid-duel-setup and leaving the match half-initialized.
            player.sendMessage("§cModel '" + modelName + "' failed to load: " + e.getMessage());
            return false;
        }

        activeTrackers.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>()).put(slot, tracker);

        // Item-mapped bones (ri_/li_ - held item shown in the model's hand) are only
        // sampled when explicitly told to; BetterModel has no listener of its own for hand
        // changes. Refresh once now, then keep them fresh via the hotbar events below.
        refreshItemBones(player);
        hideHeldItemFromOthers(player);
        return true;
    }

    /**
     * Detaches whatever model is in the given slot, if any. Safe to call even if nothing is
     * active there.
     */
    public void clear(Player player, String slot) {
        Map<String, EntityTracker> slots = activeTrackers.get(player.getUniqueId());
        if (slots == null) return;

        EntityTracker tracker = slots.remove(slot);
        if (tracker != null) {
            tracker.despawn();
        }
        if (slots.isEmpty()) {
            activeTrackers.remove(player.getUniqueId());
            restoreHeldItemToOthers(player);
        }
    }

    /**
     * Detaches every slot's model for this player - used to clean up on disconnect.
     */
    public void clearAll(Player player) {
        Map<String, EntityTracker> slots = activeTrackers.remove(player.getUniqueId());
        if (slots == null) return;

        for (EntityTracker tracker : slots.values()) {
            tracker.despawn();
        }
        if (player.isOnline()) {
            restoreHeldItemToOthers(player);
        }
    }

    /**
     * Plays the named Blockbench animation (e.g. "cast") on every model the player is
     * currently wearing. Safe no-op if they wear nothing or the model lacks the animation,
     * so spells can fire this unconditionally.
     */
    public void playAnimation(Player player, String animation) {
        Map<String, EntityTracker> slots = activeTrackers.get(player.getUniqueId());
        if (slots == null) return;
        for (EntityTracker tracker : slots.values()) {
            tracker.animate(animation);
        }
    }

    /**
     * Re-samples every item-mapped bone (ri_/li_) of the player's active models so the
     * displayed item matches what they're actually holding.
     */
    private void refreshItemBones(Player player) {
        Map<String, EntityTracker> slots = activeTrackers.get(player.getUniqueId());
        if (slots == null) return;
        for (EntityTracker tracker : slots.values()) {
            tracker.update(TrackerUpdateAction.itemMapping());
        }
        // A hand change makes vanilla broadcast the new real equipment to viewers, undoing
        // the spoof - immediately re-hide so the floating item never reappears for others.
        hideHeldItemFromOthers(player);
    }

    /**
     * Schedules the refresh for next tick - hotbar events fire BEFORE the hand actually
     * changes, so sampling immediately would still see the old item.
     */
    private void refreshItemBonesNextTick(Player player) {
        if (!activeTrackers.containsKey(player.getUniqueId())) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                refreshItemBones(player);
            }
        });
    }

    @EventHandler
    public void onHotbarSwitch(PlayerItemHeldEvent event) {
        refreshItemBonesNextTick(event.getPlayer());
    }

    @EventHandler
    public void onHandSwap(PlayerSwapHandItemsEvent event) {
        refreshItemBonesNextTick(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clearAll(event.getPlayer());
    }

    /**
     * BetterModel persists active trackers onto the player and respawns them on rejoin -
     * but our models are duel-only, so anything riding a freshly joined player (e.g. left
     * over from a shutdown mid-duel) is stale by definition. Close it out.
     */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        closeRegistry(event.getPlayer());
    }

    /**
     * The lobby is a model-free zone: whatever route brought a player here (duel end,
     * teleport, a leftover /wizardform, a BetterModel-restored tracker), arriving in the
     * lobby world strips every model so characters always look normal there - the same
     * philosophy as the lobby's forced-empty inventory.
     */
    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        // Leaving for the lobby, or leaving a duel behind in any other way: models are
        // duel-only, so anything still attached to a non-duelling player goes.
        if (!duelChecker.test(player) || player.getWorld().getName().equalsIgnoreCase(lobbyWorld)) {
            clearAll(player);
            closeRegistry(player);
        }
    }

    private void closeRegistry(Player player) {
        EntityTrackerRegistry registry = EntityTrackerRegistry.registry(player.getUniqueId());
        if (registry != null && !registry.isClosed()) {
            registry.close();
        }
    }

    /**
     * Despawns every active tracker - called on plugin shutdown so models never persist
     * onto players across a restart (BetterModel saves live trackers with the entity).
     */
    public void despawnAll() {
        for (Map<String, EntityTracker> slots : activeTrackers.values()) {
            for (EntityTracker tracker : slots.values()) {
                tracker.despawn();
            }
        }
        activeTrackers.clear();
    }
}
