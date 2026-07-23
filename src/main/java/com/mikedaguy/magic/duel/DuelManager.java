package com.mikedaguy.magic.duel;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.PlayerManager;
import com.mikedaguy.magic.arena.Arena;
import com.mikedaguy.magic.arena.ArenaManager;
import com.mikedaguy.magic.spell.Spell;
import com.mikedaguy.magic.spell.SpellManager;
import com.mikedaguy.magic.wizardmodel.WizardModelManager;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class DuelManager implements Listener {

    private static final long CHALLENGE_TIMEOUT_TICKS = 30L * 20L;
    private static final long DUEL_CONCLUSION_DELAY_TICKS = 5L * 20L;

    // BetterModel models shown for the duration of a match only, one per side, so the two
    // duelists are visually distinguishable - independent of whatever robe/cloak either of
    // them normally has equipped (own WizardModelManager slot, cleared in finishDuel).
    private static final String DUEL_MODEL_SLOT = "duel";
    private static final String DUEL_MODEL_PLAYER1 = "cloack_cloack1";
    private static final String DUEL_MODEL_PLAYER2 = "cloack_cloack2";

    private final JavaPlugin plugin;
    private final PlayerManager playerManager;
    private final ArenaManager arenaManager;
    private final SpellManager spellManager;
    private final WizardModelManager wizardModelManager;

    // target UUID -> challenger UUID
    private final Map<UUID, UUID> incomingChallenges = new HashMap<>();
    private final Map<UUID, BukkitTask> challengeTimeouts = new HashMap<>();

    // player UUID -> active duel (both participants map to the same Duel instance)
    private final Map<UUID, Duel> activeDuels = new HashMap<>();

    // player UUID -> winner UUID, set right before death so the respawn handler knows the outcome
    private final Map<UUID, UUID> pendingRespawnWinner = new HashMap<>();
    private final Map<UUID, Duel> pendingRespawnDuel = new HashMap<>();

    // player UUID -> snapshot to restore next time they log back in, if they quit mid-duel
    private final Map<UUID, PlayerSnapshot> pendingRejoinRestore = new HashMap<>();

    // Players whose duel has been decided but not yet cleaned up (the few seconds between a
    // kill and finishDuel) - casting is locked for them so the winner can't keep firing
    // spells at the defeated player or around the arena after the round is over.
    private final Set<UUID> castingLocked = new HashSet<>();

    // notified (with the finished Duel) whenever a duel wraps up, win/loss/forfeit alike -
    // lets other systems (e.g. the NPC arena queue) know an arena instance is free again
    private final List<Consumer<Duel>> duelEndListeners = new ArrayList<>();

    // notified with (winnerId, loserId) only when a duel actually resolved to a winner -
    // lets systems like the leaderboard record a result without caring about arena bookkeeping
    private final List<BiConsumer<UUID, UUID>> duelResultListeners = new ArrayList<>();


    public DuelManager(JavaPlugin plugin, PlayerManager playerManager, ArenaManager arenaManager,
                        SpellManager spellManager, WizardModelManager wizardModelManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.arenaManager = arenaManager;
        this.spellManager = spellManager;
        this.wizardModelManager = wizardModelManager;
    }

    public boolean isDueling(Player player) {
        return activeDuels.containsKey(player.getUniqueId());
    }

    /**
     * True while the player's duel has been decided but not yet cleaned up - spells are
     * disabled in that window (checked by SpellManager#attemptCast).
     */
    public boolean isCastingLocked(Player player) {
        return castingLocked.contains(player.getUniqueId());
    }

    public Duel getDuel(Player player) {
        return activeDuels.get(player.getUniqueId());
    }

    public void onDuelEnd(Consumer<Duel> listener) {
        duelEndListeners.add(listener);
    }

    public void onDuelResult(BiConsumer<UUID, UUID> listener) {
        duelResultListeners.add(listener);
    }

    public void challenge(Player challenger, Player target) {
        if (challenger.equals(target)) {
            challenger.sendMessage("§cYou can't duel yourself.");
            return;
        }
        if (isDueling(challenger)) {
            challenger.sendMessage("§cYou are already in a duel.");
            return;
        }
        if (isDueling(target)) {
            challenger.sendMessage("§c" + target.getName() + " is already in a duel.");
            return;
        }
        if (arenaManager.findFreeArena().isEmpty()) {
            challenger.sendMessage("§cNo duel arenas are free or configured right now.");
            return;
        }

        clearChallenge(target.getUniqueId());
        incomingChallenges.put(target.getUniqueId(), challenger.getUniqueId());
        BukkitTask timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            UUID stillPending = incomingChallenges.remove(target.getUniqueId());
            challengeTimeouts.remove(target.getUniqueId());
            if (stillPending != null) {
                Player stillChallenger = Bukkit.getPlayer(stillPending);
                if (stillChallenger != null) {
                    stillChallenger.sendMessage("§cYour duel challenge to " + target.getName() + " timed out.");
                }
                target.sendMessage("§7The duel challenge from " + challenger.getName() + " expired.");
            }
        }, CHALLENGE_TIMEOUT_TICKS);
        challengeTimeouts.put(target.getUniqueId(), timeout);

        challenger.sendMessage("§aDuel challenge sent to " + target.getName() + ". They have 30 seconds to /duel accept.");
        target.sendMessage("§e" + challenger.getName() + " has challenged you to a duel! Type §a/duel accept §eor §c/duel deny§e.");
    }

    public void accept(Player target) {
        UUID challengerId = incomingChallenges.remove(target.getUniqueId());
        clearChallenge(target.getUniqueId());
        if (challengerId == null) {
            target.sendMessage("§cYou have no pending duel challenge.");
            return;
        }
        Player challenger = Bukkit.getPlayer(challengerId);
        if (challenger == null || !challenger.isOnline()) {
            target.sendMessage("§cThat player is no longer online.");
            return;
        }
        if (isDueling(challenger) || isDueling(target)) {
            target.sendMessage("§cOne of you is already in a duel.");
            return;
        }
        Optional<Arena> freeArena = arenaManager.findFreeArena();
        if (freeArena.isEmpty()) {
            target.sendMessage("§cNo duel arenas are free right now. Try again shortly.");
            challenger.sendMessage("§cNo duel arenas are free right now. Try again shortly.");
            return;
        }

        startDuel(challenger, target, freeArena.get());
    }

    public void deny(Player target) {
        UUID challengerId = incomingChallenges.remove(target.getUniqueId());
        clearChallenge(target.getUniqueId());
        if (challengerId == null) {
            target.sendMessage("§cYou have no pending duel challenge.");
            return;
        }
        target.sendMessage("§7You declined the duel.");
        Player challenger = Bukkit.getPlayer(challengerId);
        if (challenger != null) {
            challenger.sendMessage("§c" + target.getName() + " declined your duel challenge.");
        }
    }

    private void clearChallenge(UUID targetId) {
        BukkitTask task = challengeTimeouts.remove(targetId);
        if (task != null) {
            task.cancel();
        }
    }

    /**
     * Starts a duel directly in the given arena, bypassing the challenge/accept flow.
     * Used by the challenge-based /duel accept path, and by the NPC arena queue once
     * it has paired up two waiting players in the same arena instance.
     */
    public void startDuel(Player p1, Player p2, Arena arena) {
        startDuel(p1, p2, arena, Map.of());
    }

    /**
     * Same as startDuel(p1, p2, arena), but lets a caller supply an already-captured
     * PlayerSnapshot for a player instead of capturing their current inventory. The NPC
     * arena queue uses this for a player who was snapshotted (and emptied out) back when
     * they first joined the queue, so their true pre-queue inventory - not their empty
     * queue-waiting inventory - is what gets restored once the duel ends.
     */
    public void startDuel(Player p1, Player p2, Arena arena, Map<UUID, PlayerSnapshot> preCapturedSnapshots) {
        World world = arenaManager.resolveWorld(arena);
        if (world == null) {
            p1.sendMessage("§cArena world '" + arena.getWorldName() + "' is not loaded.");
            p2.sendMessage("§cArena world '" + arena.getWorldName() + "' is not loaded.");
            return;
        }

        arena.setInUse(true);
        Duel duel = new Duel(p1.getUniqueId(), p2.getUniqueId(), arena);
        duel.putSnapshot(p1.getUniqueId(), preCapturedSnapshots.getOrDefault(p1.getUniqueId(), PlayerSnapshot.capture(p1)));
        duel.putSnapshot(p2.getUniqueId(), preCapturedSnapshots.getOrDefault(p2.getUniqueId(), PlayerSnapshot.capture(p2)));
        activeDuels.put(p1.getUniqueId(), duel);
        activeDuels.put(p2.getUniqueId(), duel);

        Location spawn1 = arena.getSpawn1(world);
        Location spawn2 = arena.getSpawn2(world);
        p1.teleport(spawn1);
        p2.teleport(spawn2);

        for (Player p : new Player[]{p1, p2}) {
            MagicPlayer mp = playerManager.getMagicPlayer(p);
            p.getInventory().clear();
            if (mp != null) {
                mp.resetForDuel();
            }
            for (Spell spell : spellManager.getSpells()) {
                p.getInventory().addItem(spellManager.createItem(spell));
            }
            spellManager.clearCooldowns(p);
            // Vanilla damage (fall, fire, melee, etc.) is blocked entirely - only the custom
            // health system tracked in MagicPlayer should ever move while a duel is active.
            p.setInvulnerable(true);
            p.sendMessage("§bThe duel has begun! Fight " + (p == p1 ? p2.getName() : p1.getName()) + "!");
        }

        // Attach models AFTER the spell kit is in the inventory: the model's item bones
        // (ri_/li_) sample the wearer's held item when the model spawns, so attaching
        // first would capture an empty hand.
        if (wizardModelManager != null) {
            wizardModelManager.setModel(p1, DUEL_MODEL_SLOT, DUEL_MODEL_PLAYER1);
            wizardModelManager.setModel(p2, DUEL_MODEL_SLOT, DUEL_MODEL_PLAYER2);
        }
    }

    /**
     * Applies spell damage from attacker to victim, accounting for an active shield,
     * and triggers a duel win if the victim's custom health drops to zero.
     */
    public void applyDamage(Player attacker, Player victim, double amount) {
        MagicPlayer victimData = playerManager.getMagicPlayer(victim);
        if (victimData == null) return;

        double dealt = victimData.applyIncomingDamage(amount);
        victim.sendMessage("§cYou were hit by " + attacker.getName() + " for " + (int) dealt
                + "! Health: " + (int) victimData.getCustomHealth() + "/" + (int) victimData.getMaxCustomHealth());
        attacker.sendMessage("§aYou hit " + victim.getName() + " for " + (int) dealt
                + "! Their health: " + (int) victimData.getCustomHealth() + "/" + (int) victimData.getMaxCustomHealth());

        // Landing a hit earns the attacker a hit charge, the currency for utility spells
        // (heal, blink) - see SpellManager#attemptCast.
        MagicPlayer attackerData = playerManager.getMagicPlayer(attacker);
        if (attackerData != null) {
            attackerData.addHitCharge();
            attacker.sendMessage("§6+1 hit charge! (§e" + attackerData.getHitCharges() + "§6)");
        }

        if (victimData.getCustomHealth() <= 0) {
            Duel duel = getDuel(victim);
            if (duel != null && duel.contains(attacker.getUniqueId())) {
                // Duelists are invulnerable, so their real health never actually reaches 0 -
                // conclude the duel directly instead of forcing a death/respawn cycle.
                beginDuelConclusion(duel, attacker.getUniqueId(), victim);
            } else {
                // No duel to protect (e.g. open-world spell combat) - let a real death happen.
                victim.setHealth(0.0);
            }
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Duel duel = getDuel(victim);
        if (duel == null) return;

        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setDeathMessage(null);

        // Duelists are invulnerable and custom-health losses now end the duel directly via
        // applyDamage, so a dueling player should never actually reach this event. If one
        // somehow still does (e.g. void damage bypassing invulnerability), fall back to
        // declaring their opponent the winner on respawn rather than leaving the duel stuck.
        UUID winnerId = duel.getOpponent(victim.getUniqueId());
        pendingRespawnWinner.put(victim.getUniqueId(), winnerId);
        pendingRespawnDuel.put(victim.getUniqueId(), duel);
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Duel duel = pendingRespawnDuel.remove(uuid);
        UUID winnerId = pendingRespawnWinner.remove(uuid);
        if (duel == null) return;

        PlayerSnapshot snapshot = duel.getSnapshot(uuid);
        if (snapshot != null) {
            event.setRespawnLocation(snapshot.getLocation());
        }

        Bukkit.getScheduler().runTask(plugin, () -> finishDuel(duel, winnerId));
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Duel duel = getDuel(player);
        if (duel == null) return;

        UUID opponentId = duel.getOpponent(player.getUniqueId());
        Player opponent = opponentId != null ? Bukkit.getPlayer(opponentId) : null;

        PlayerSnapshot quitterSnapshot = duel.getSnapshot(player.getUniqueId());
        if (quitterSnapshot != null) {
            pendingRejoinRestore.put(player.getUniqueId(), quitterSnapshot);
        }

        if (opponent != null) {
            opponent.sendMessage("§e" + player.getName() + " disconnected. You win by forfeit!");
        }
        finishDuel(duel, opponentId);
    }

    /**
     * Kicks off a win by custom-health depletion: the loser is dropped into spectator mode
     * immediately (rather than dying) and the winner is told they've won, then both are
     * actually restored and sent back to their pre-duel state a few seconds later via
     * finishDuel. isDueling()/arena.isInUse() stay true for that whole window, so nothing
     * else (matchmaking, the NPC queue) treats this arena as free until it's truly done.
     */
    private void beginDuelConclusion(Duel duel, UUID winnerId, Player loser) {
        // The round is decided - no more spells from either side while the arena winds down.
        castingLocked.add(duel.getPlayer1());
        castingLocked.add(duel.getPlayer2());

        loser.setGameMode(GameMode.SPECTATOR);
        loser.sendMessage("§cYou lost the duel! Returning to the lobby shortly...");

        Player winner = Bukkit.getPlayer(winnerId);
        if (winner != null) {
            winner.sendMessage("§aYou won the duel! Returning to the lobby shortly...");
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> finishDuel(duel, winnerId), DUEL_CONCLUSION_DELAY_TICKS);
    }

    /**
     * Restores inventory/location/gamemode for both duelists, frees the arena, and clears duel state.
     * Safe to call once per duel; subsequent calls for the same duel are no-ops.
     */
    private void finishDuel(Duel duel, UUID winnerId) {
        if (activeDuels.get(duel.getPlayer1()) != duel && activeDuels.get(duel.getPlayer2()) != duel) {
            return; // already finished
        }

        for (UUID uuid : new UUID[]{duel.getPlayer1(), duel.getPlayer2()}) {
            activeDuels.remove(uuid);
            castingLocked.remove(uuid);
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) continue;

            player.setInvulnerable(false);
            if (wizardModelManager != null) {
                wizardModelManager.clear(player, DUEL_MODEL_SLOT);
            }

            PlayerSnapshot snapshot = duel.getSnapshot(uuid);
            if (snapshot != null) {
                snapshot.restoreInventoryAndState(player);
                if (!player.getLocation().getWorld().equals(snapshot.getLocation().getWorld())
                        || player.getLocation().distanceSquared(snapshot.getLocation()) > 1.0) {
                    player.teleport(snapshot.getLocation());
                }
            }
            MagicPlayer mp = playerManager.getMagicPlayer(player);
            if (mp != null) {
                mp.resetForDuel();
            }
            spellManager.clearCooldowns(player);

            if (winnerId != null) {
                player.sendMessage(uuid.equals(winnerId) ? "§eYou won the duel!" : "§cYou lost the duel.");
            } else {
                player.sendMessage("§7The duel has ended.");
            }
        }

        // BetterModel hides the real player (and now their equipment) at the packet level
        // while a duel model is active; despawning the tracker is supposed to undo that,
        // but any packet that slipped through around the cross-world teleport would leave a
        // player half-invisible in the lobby. A hide/show cycle per viewer forces the
        // server to fully destroy and re-spawn each duelist for everyone, guaranteeing they
        // render normally again. Run a tick later so it happens after the teleports settle.
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (UUID uuid : new UUID[]{duel.getPlayer1(), duel.getPlayer2()}) {
                Player player = Bukkit.getPlayer(uuid);
                if (player == null || !player.isOnline()) continue;
                for (Player viewer : Bukkit.getOnlinePlayers()) {
                    if (viewer.equals(player)) continue;
                    viewer.hidePlayer(plugin, player);
                    viewer.showPlayer(plugin, player);
                }
            }
        });

        duel.getArena().setInUse(false);
        for (Consumer<Duel> listener : duelEndListeners) {
            listener.accept(duel);
        }

        if (winnerId != null) {
            UUID loserId = duel.getOpponent(winnerId);
            if (loserId != null) {
                for (BiConsumer<UUID, UUID> listener : duelResultListeners) {
                    listener.accept(winnerId, loserId);
                }
            }
        }
    }

    /**
     * Called by the join listener; returns and clears any pending restore for a player
     * who disconnected mid-duel, so their pre-duel state can be reapplied on rejoin.
     */
    public PlayerSnapshot consumeRejoinSnapshot(UUID uuid) {
        return pendingRejoinRestore.remove(uuid);
    }
}
