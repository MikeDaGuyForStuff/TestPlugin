package com.mikedaguy.magic;

import com.mikedaguy.magic.arena.Arena;
import com.mikedaguy.magic.arena.ArenaManager;
import com.mikedaguy.magic.duel.DuelManager;
import com.mikedaguy.magic.spell.Spell;
import com.mikedaguy.magic.spell.SpellListener;
import com.mikedaguy.magic.spell.SpellManager;
import com.mikedaguy.magic.spell.SpellMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

public final class Magic extends JavaPlugin implements TabCompleter {

    private static final double MANA_REGEN_AMOUNT = 1.0;
    private static final long MANA_REGEN_INTERVAL_TICKS = 20L;

    private PlayerManager playerManager;
    private MultiverseHook multiverseHook;
    private ArenaManager arenaManager;
    private SpellManager spellManager;
    private DuelManager duelManager;

    // Lets zombies count as valid fireball targets, so spells can be solo-tested without a second player online.
    private final AtomicBoolean treatZombiesAsPlayers = new AtomicBoolean(true);

    @Override
    public void onEnable() {
        getLogger().info("Magic plugin enabled!");

        playerManager = new PlayerManager();

        multiverseHook = new MultiverseHook(this);
        multiverseHook.setup();

        arenaManager = new ArenaManager(this, multiverseHook);
        arenaManager.load();

        spellManager = new SpellManager(this);
        duelManager = new DuelManager(this, playerManager, arenaManager, spellManager);
        spellManager.registerCombatSpells(duelManager);

        getServer().getPluginManager().registerEvents(
                new SpellListener(playerManager, spellManager, duelManager, treatZombiesAsPlayers), this);
        getServer().getPluginManager().registerEvents(new SpellMenu(playerManager, spellManager), this);
        getServer().getPluginManager().registerEvents(new PlayerConnectionListener(playerManager, duelManager), this);
        getServer().getPluginManager().registerEvents(duelManager, this);

        for (String command : new String[]{"duel", "duelarena", "getspell", "magictoggle"}) {
            if (getCommand(command) != null) {
                getCommand(command).setTabCompleter(this);
            }
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player player : getServer().getOnlinePlayers()) {
                    MagicPlayer magicPlayer = playerManager.getMagicPlayer(player);
                    if (magicPlayer != null) {
                        magicPlayer.regenerateMana(MANA_REGEN_AMOUNT);
                    }
                }
            }
        }.runTaskTimer(this, 0L, MANA_REGEN_INTERVAL_TICKS);
    }

    @Override
    public void onDisable() {
        getLogger().info("Magic plugin disabled!");
        if (arenaManager != null) {
            arenaManager.save();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase()) {
            case "magicstats":
                return handleMagicStats(sender);
            case "sethealth":
                return handleSetHealth(sender, args);
            case "setmana":
                return handleSetMana(sender, args);
            case "getspell":
                return handleGetSpell(sender, args);
            case "duel":
                return handleDuel(sender, args);
            case "duelarena":
                return handleDuelArena(sender, args);
            case "magictoggle":
                return handleMagicToggle(sender, args);
            default:
                return false;
        }
    }

    private boolean handleMagicStats(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cOnly players can use this command.");
            return true;
        }
        MagicPlayer magicPlayer = playerManager.getMagicPlayer(player);
        if (magicPlayer == null) {
            player.sendMessage("§cYour magic data could not be found. Please relog.");
            return true;
        }
        player.sendMessage("§b--- Your Magic Stats ---");
        player.sendMessage("§aHealth: " + (int) magicPlayer.getCustomHealth() + "/" + (int) magicPlayer.getMaxCustomHealth());
        player.sendMessage("§9Mana: " + (int) magicPlayer.getMana() + "/" + (int) magicPlayer.getMaxMana());
        return true;
    }

    private boolean handleSetHealth(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.sethealth")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (args.length != 2) {
            sender.sendMessage("§cUsage: /sethealth <player> <amount>");
            return true;
        }
        Player target = getServer().getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage("§cPlayer not found.");
            return true;
        }
        try {
            double amount = Double.parseDouble(args[1]);
            MagicPlayer magicPlayer = playerManager.getMagicPlayer(target);
            if (magicPlayer == null) {
                sender.sendMessage("§cTarget player's magic data not found. Please ask them to relog.");
                return true;
            }
            magicPlayer.setCustomHealth(amount);
            sender.sendMessage("§aSet " + target.getName() + "'s health to " + (int) amount + ".");
            target.sendMessage("§aYour health has been set to " + (int) amount + " by an admin.");
        } catch (NumberFormatException e) {
            sender.sendMessage("§cInvalid health amount.");
        }
        return true;
    }

    private boolean handleSetMana(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.setmana")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (args.length != 2) {
            sender.sendMessage("§cUsage: /setmana <player> <amount>");
            return true;
        }
        Player target = getServer().getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage("§cPlayer not found.");
            return true;
        }
        try {
            double amount = Double.parseDouble(args[1]);
            MagicPlayer magicPlayer = playerManager.getMagicPlayer(target);
            if (magicPlayer == null) {
                sender.sendMessage("§cTarget player's magic data not found. Please ask them to relog.");
                return true;
            }
            magicPlayer.setMana(amount);
            sender.sendMessage("§aSet " + target.getName() + "'s mana to " + (int) amount + ".");
            target.sendMessage("§aYour mana has been set to " + (int) amount + " by an admin.");
        } catch (NumberFormatException e) {
            sender.sendMessage("§cInvalid mana amount.");
        }
        return true;
    }

    private boolean handleGetSpell(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cOnly players can use this command.");
            return true;
        }
        if (args.length != 1) {
            String available = spellManager.getSpells().stream().map(Spell::getId).collect(Collectors.joining(", "));
            player.sendMessage("§cUsage: /getspell <id|all>. Available: " + available);
            return true;
        }
        if (args[0].equalsIgnoreCase("all")) {
            for (Spell spell : spellManager.getSpells()) {
                player.getInventory().addItem(spellManager.createItem(spell));
            }
            player.sendMessage("§aYou received the full spell kit - press F to open the spellbook menu, or right-click a staff to cast it!");
            return true;
        }
        Spell spell = spellManager.getSpell(args[0].toLowerCase());
        if (spell == null) {
            player.sendMessage("§cUnknown spell '" + args[0] + "'.");
            return true;
        }
        player.getInventory().addItem(spellManager.createItem(spell));
        player.sendMessage("§aYou received the " + spell.getId() + " staff!");
        return true;
    }

    private boolean handleDuel(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cOnly players can use this command.");
            return true;
        }
        if (args.length != 1) {
            player.sendMessage("§cUsage: /duel <player|accept|deny>");
            return true;
        }
        if (args[0].equalsIgnoreCase("accept")) {
            duelManager.accept(player);
            return true;
        }
        if (args[0].equalsIgnoreCase("deny")) {
            duelManager.deny(player);
            return true;
        }
        Player target = getServer().getPlayer(args[0]);
        if (target == null) {
            player.sendMessage("§cPlayer not found.");
            return true;
        }
        duelManager.challenge(player, target);
        return true;
    }

    private boolean handleDuelArena(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.duelarena")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("§cUsage: /duelarena <create|remove|setspawn1|setspawn2|list> [name] [world]");
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "create": {
                if (args.length != 3) {
                    sender.sendMessage("§cUsage: /duelarena create <name> <world>");
                    return true;
                }
                String worldName = args[2];
                if (Bukkit.getWorld(worldName) == null && !multiverseHook.isManagedWorld(worldName)) {
                    sender.sendMessage("§cWorld '" + worldName + "' does not exist or is not loaded.");
                    return true;
                }
                boolean created = arenaManager.createArena(args[1], worldName);
                sender.sendMessage(created
                        ? "§aArena '" + args[1] + "' created in world '" + worldName + "'. Fine-tune spawns with /duelarena setspawn1|2."
                        : "§cAn arena named '" + args[1] + "' already exists.");
                return true;
            }
            case "remove": {
                if (args.length != 2) {
                    sender.sendMessage("§cUsage: /duelarena remove <name>");
                    return true;
                }
                boolean removed = arenaManager.removeArena(args[1]);
                sender.sendMessage(removed ? "§aArena '" + args[1] + "' removed." : "§cNo such arena.");
                return true;
            }
            case "setspawn1":
            case "setspawn2": {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cOnly players can use this command.");
                    return true;
                }
                if (args.length != 2) {
                    sender.sendMessage("§cUsage: /duelarena " + sub + " <name>");
                    return true;
                }
                Arena arena = arenaManager.getArena(args[1]);
                if (arena == null) {
                    player.sendMessage("§cNo such arena.");
                    return true;
                }
                Location loc = player.getLocation();
                if (sub.equals("setspawn1")) {
                    arena.setSpawn1(loc);
                } else {
                    arena.setSpawn2(loc);
                }
                arenaManager.save();
                player.sendMessage("§aSet " + sub.substring(3) + " for arena '" + arena.getName() + "' to your current location.");
                return true;
            }
            case "list": {
                if (arenaManager.getArenas().isEmpty()) {
                    sender.sendMessage("§7No duel arenas configured.");
                    return true;
                }
                sender.sendMessage("§b--- Duel Arenas ---");
                for (Arena arena : arenaManager.getArenas()) {
                    World world = arenaManager.resolveWorld(arena);
                    sender.sendMessage(String.format("§7- %s (world: %s, loaded: %s, ready: %s, in use: %s)",
                            arena.getName(), arena.getWorldName(), world != null, arena.isReady(), arena.isInUse()));
                }
                return true;
            }
            default:
                sender.sendMessage("§cUsage: /duelarena <create|remove|setspawn1|setspawn2|list> [name] [world]");
                return true;
        }
    }

    private boolean handleMagicToggle(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.magictoggle")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (args.length != 1 || !args[0].equalsIgnoreCase("zombies")) {
            sender.sendMessage("§cUsage: /magictoggle zombies");
            return true;
        }
        boolean nowEnabled = treatZombiesAsPlayers.updateAndGet(current -> !current);
        sender.sendMessage(nowEnabled
                ? "§aZombies will now be treated as valid fireball targets."
                : "§7Zombies will no longer be treated as valid fireball targets.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        switch (command.getName().toLowerCase()) {
            case "duel":
                if (args.length == 1) {
                    options.addAll(Arrays.asList("accept", "deny"));
                    for (Player player : getServer().getOnlinePlayers()) {
                        options.add(player.getName());
                    }
                }
                break;
            case "duelarena":
                if (args.length == 1) {
                    options.addAll(Arrays.asList("create", "remove", "setspawn1", "setspawn2", "list"));
                } else if (args.length == 2 && !args[0].equalsIgnoreCase("create")) {
                    options.addAll(arenaManager.getArenaNames());
                } else if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
                    for (World world : getServer().getWorlds()) {
                        options.add(world.getName());
                    }
                }
                break;
            case "getspell":
                if (args.length == 1) {
                    options.add("all");
                    for (Spell spell : spellManager.getSpells()) {
                        options.add(spell.getId());
                    }
                }
                break;
            case "magictoggle":
                if (args.length == 1) {
                    options.add("zombies");
                }
                break;
            default:
                break;
        }
        String current = args.length > 0 ? args[args.length - 1].toLowerCase() : "";
        return options.stream().filter(o -> o.toLowerCase().startsWith(current)).collect(Collectors.toList());
    }
}
