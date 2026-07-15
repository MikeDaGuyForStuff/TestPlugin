package com.mikedaguy.magic.duel;

import com.mikedaguy.magic.MagicPlayer;
import com.mikedaguy.magic.PlayerManager;
import com.mikedaguy.magic.arena.Arena;
import com.mikedaguy.magic.arena.ArenaManager;
import com.mikedaguy.magic.spell.Spell;
import com.mikedaguy.magic.spell.SpellManager;
import org.bukkit.Bukkit;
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

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class DuelManager implements Listener {

    private static final long CHALLENGE_TIMEOUT_TICKS = 30L * 20L;

    private final JavaPlugin plugin;
    private final PlayerManager playerManager;
    private final ArenaManager arenaManager;
    private final SpellManager spellManager;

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

    public DuelManager(JavaPlugin plugin, PlayerManager playerManager, ArenaManager arenaManager, SpellManager spellManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.arenaManager = arenaManager;
        this.spellManager = spellManager;
    }

    public boolean isDueling(Player player) {
        return activeDuels.containsKey(player.getUniqueId());
    }

    public Duel getDuel(Player player) {
        return activeDuels.get(player.getUniqueId());
    }

    public Player getOpponent(Player player) {
        Duel duel = getDuel(player);
        if (duel == null) return null;
        UUID opponentId = duel.getOpponent(player.getUniqueId());
        return opponentId != null ? Bukkit.getPlayer(opponentId) : null;
    }

    public boolean areOpponents(Player a, Player b) {
        Duel duel = getDuel(a);
        return duel != null && duel.contains(b.getUniqueId());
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

    private void startDuel(Player p1, Player p2, Arena arena) {
        World world = arenaManager.resolveWorld(arena);
        if (world == null) {
            p1.sendMessage("§cArena world '" + arena.getWorldName() + "' is not loaded.");
            p2.sendMessage("§cArena world '" + arena.getWorldName() + "' is not loaded.");
            return;
        }

        arena.setInUse(true);
        Duel duel = new Duel(p1.getUniqueId(), p2.getUniqueId(), arena);
        duel.putSnapshot(p1.getUniqueId(), PlayerSnapshot.capture(p1));
        duel.putSnapshot(p2.getUniqueId(), PlayerSnapshot.capture(p2));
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
            p.sendMessage("§bThe duel has begun! Fight " + (p == p1 ? p2.getName() : p1.getName()) + "!");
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

        if (victimData.getCustomHealth() <= 0) {
            Duel duel = getDuel(victim);
            if (duel != null && duel.contains(attacker.getUniqueId())) {
                pendingRespawnWinner.put(victim.getUniqueId(), attacker.getUniqueId());
                pendingRespawnDuel.put(victim.getUniqueId(), duel);
            }
            victim.setHealth(0.0);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        if (!isDueling(victim)) return;

        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setDeathMessage(null);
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
     * Restores inventory/location/gamemode for both duelists, frees the arena, and clears duel state.
     * Safe to call once per duel; subsequent calls for the same duel are no-ops.
     */
    private void finishDuel(Duel duel, UUID winnerId) {
        if (activeDuels.get(duel.getPlayer1()) != duel && activeDuels.get(duel.getPlayer2()) != duel) {
            return; // already finished
        }

        for (UUID uuid : new UUID[]{duel.getPlayer1(), duel.getPlayer2()}) {
            activeDuels.remove(uuid);
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) continue;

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

        duel.getArena().setInUse(false);
    }

    /**
     * Called by the join listener; returns and clears any pending restore for a player
     * who disconnected mid-duel, so their pre-duel state can be reapplied on rejoin.
     */
    public PlayerSnapshot consumeRejoinSnapshot(UUID uuid) {
        return pendingRejoinRestore.remove(uuid);
    }
}
