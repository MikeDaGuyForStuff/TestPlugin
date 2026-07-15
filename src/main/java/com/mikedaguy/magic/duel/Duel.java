package com.mikedaguy.magic.duel;

import com.mikedaguy.magic.arena.Arena;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class Duel {

    private final UUID player1;
    private final UUID player2;
    private final Arena arena;
    private final Map<UUID, PlayerSnapshot> snapshots = new HashMap<>();
    private final long startTimeMillis;

    public Duel(UUID player1, UUID player2, Arena arena) {
        this.player1 = player1;
        this.player2 = player2;
        this.arena = arena;
        this.startTimeMillis = System.currentTimeMillis();
    }

    public UUID getPlayer1() {
        return player1;
    }

    public UUID getPlayer2() {
        return player2;
    }

    public Arena getArena() {
        return arena;
    }

    public long getStartTimeMillis() {
        return startTimeMillis;
    }

    public boolean contains(UUID uuid) {
        return player1.equals(uuid) || player2.equals(uuid);
    }

    public UUID getOpponent(UUID uuid) {
        if (player1.equals(uuid)) return player2;
        if (player2.equals(uuid)) return player1;
        return null;
    }

    public void putSnapshot(UUID uuid, PlayerSnapshot snapshot) {
        snapshots.put(uuid, snapshot);
    }

    public PlayerSnapshot getSnapshot(UUID uuid) {
        return snapshots.get(uuid);
    }
}
