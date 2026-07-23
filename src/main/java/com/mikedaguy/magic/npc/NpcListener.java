package com.mikedaguy.magic.npc;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.ArmorStand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.persistence.PersistentDataType;

public class NpcListener implements Listener {

    private final NpcArenaManager npcArenaManager;
    private final NamespacedKey arenaKey;

    public NpcListener(NpcArenaManager npcArenaManager, NamespacedKey arenaKey) {
        this.npcArenaManager = npcArenaManager;
        this.arenaKey = arenaKey;
    }

    @EventHandler
    public void onInteract(PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof ArmorStand stand)) return;
        String arenaName = stand.getPersistentDataContainer().get(arenaKey, PersistentDataType.STRING);
        if (arenaName == null) return;

        event.setCancelled(true);
        npcArenaManager.handleInteract(event.getPlayer(), arenaName);
    }

    @EventHandler
    public void onManipulate(PlayerArmorStandManipulateEvent event) {
        if (isNpc(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof ArmorStand stand && isNpc(stand)) {
            event.setCancelled(true);
        }
    }

    private boolean isNpc(ArmorStand stand) {
        return stand.getPersistentDataContainer().has(arenaKey, PersistentDataType.STRING);
    }
}
