package com.mikedaguy.magic;

import com.mikedaguy.magic.arena.Arena;
import com.mikedaguy.magic.arena.ArenaManager;
import com.mikedaguy.magic.cosmetic.CosmeticsManager;
import com.mikedaguy.magic.cosmetic.CosmeticsMenu;
import com.mikedaguy.magic.cosmetic.DailyChestSpin;
import com.mikedaguy.magic.duel.DuelManager;
import com.mikedaguy.magic.leaderboard.LeaderboardManager;
import com.mikedaguy.magic.npc.NpcArenaManager;
import com.mikedaguy.magic.npc.NpcListener;
import com.mikedaguy.magic.resourcepack.ResourcePackServer;
import com.mikedaguy.magic.spell.Spell;
import com.mikedaguy.magic.spell.SpellListener;
import com.mikedaguy.magic.spell.SpellManager;
import com.mikedaguy.magic.spell.SpellMenu;
import com.mikedaguy.magic.wizardmodel.ArmatureConverter;
import com.mikedaguy.magic.wizardmodel.BetterModelReloader;
import com.mikedaguy.magic.wizardmodel.ModelHitBoxResolver;
import com.mikedaguy.magic.wizardmodel.WizardModelManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

public final class Magic extends JavaPlugin implements TabCompleter {

    private PlayerManager playerManager;
    private MultiverseHook multiverseHook;
    private ArenaManager arenaManager;
    private SpellManager spellManager;
    private DuelManager duelManager;
    private NpcArenaManager npcArenaManager;
    private NamespacedKey npcArenaKey;
    private LeaderboardManager leaderboardManager;
    private ResourcePackServer resourcePackServer;
    private WizardModelManager wizardModelManager;
    private CosmeticsManager cosmeticsManager;
    private CosmeticsMenu cosmeticsMenu;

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

        saveDefaultConfig();

        // Identity by default; swapped for the BetterModel-backed resolver below so spell
        // hits on a model's oversized hitbox count as hits on the player wearing it.
        UnaryOperator<Entity> hitResolver = UnaryOperator.identity();

        Plugin betterModelPlugin = getServer().getPluginManager().getPlugin("BetterModel");
        if (betterModelPlugin != null && betterModelPlugin.isEnabled()) {
            wizardModelManager = new WizardModelManager(this, getConfig().getString("lobby.world", "lobby"));
            getServer().getPluginManager().registerEvents(wizardModelManager, this);
            hitResolver = new ModelHitBoxResolver();
            getLogger().info("BetterModel detected - duel wizard models are available.");

            // BetterModel silently skips Blockbench's newer armature/bone rig elements, so
            // convert any found in its models folder into plain groups it understands and
            // re-import. Makes armature-rigged models (e.g. an ri_staff item bone) just work.
            // The reload-start hook repeats the conversion at the front of every BetterModel
            // reload - including plain /bm reload - so freshly saved armature rigs are always
            // converted before import, whichever way a reload gets triggered.
            BetterModelReloader.onReloadStart(this::convertArmatures);
            if (convertArmatures() > 0) {
                BetterModelReloader.reload();
            }
        } else {
            getLogger().info("BetterModel not found - duel wizard models will be unavailable.");
        }

        spellManager = new SpellManager(this);
        duelManager = new DuelManager(this, playerManager, arenaManager, spellManager, wizardModelManager);
        spellManager.registerCombatSpells(duelManager, hitResolver);
        if (wizardModelManager != null) {
            // Duel models are stripped from anyone not currently in a duel - see the sweep
            // in WizardModelManager, which is what keeps them out of the lobby for good.
            wizardModelManager.setDuelChecker(duelManager::isDueling);
        }
        if (wizardModelManager != null) {
            // Any spell cast plays the wearer's model animation named "cast" (if the model
            // has one) - this is how staff/arm motion gets animated per model in Blockbench.
            // Spells whose id is listed here play no animation (e.g. the dash-style blink,
            // which shouldn't wind up like a projectile cast).
            Set<String> noCastAnimationSpells = Set.of("blink");
            spellManager.onCast((player, spell) -> {
                if (!noCastAnimationSpells.contains(spell.getId())) {
                    wizardModelManager.playAnimation(player, "cast");
                }
            });
        }

        npcArenaKey = new NamespacedKey(this, "npc_arena");
        npcArenaManager = new NpcArenaManager(this, arenaManager, duelManager);
        duelManager.onDuelEnd(npcArenaManager::handleDuelEnd);

        leaderboardManager = new LeaderboardManager(this);
        leaderboardManager.load();
        duelManager.onDuelResult(leaderboardManager::recordResult);

        cosmeticsManager = new CosmeticsManager(this, getConfig().getString("lobby.world", "lobby"),
                getConfig().getLong("daily-chest.cooldown-seconds", 86400L));
        cosmeticsManager.load();
        cosmeticsMenu = new CosmeticsMenu(cosmeticsManager);
        DailyChestSpin dailyChestSpin = new DailyChestSpin(this, cosmeticsManager);
        getServer().getPluginManager().registerEvents(dailyChestSpin, this);
        cosmeticsManager.setSpinner(dailyChestSpin::start);

        if (getConfig().getBoolean("resource-pack.enabled", false)) {
            resourcePackServer = new ResourcePackServer(
                    this,
                    getConfig().getString("resource-pack.host", "localhost"),
                    getConfig().getInt("resource-pack.port", 25566),
                    getConfig().getBoolean("resource-pack.force", false),
                    getConfig().getString("resource-pack.prompt", ""));
            resourcePackServer.start();
        }

        getServer().getPluginManager().registerEvents(
                new SpellListener(playerManager, spellManager, duelManager, treatZombiesAsPlayers, hitResolver), this);
        getServer().getPluginManager().registerEvents(new SpellMenu(playerManager, spellManager), this);
        getServer().getPluginManager().registerEvents(
                new PlayerConnectionListener(playerManager, duelManager, resourcePackServer), this);
        getServer().getPluginManager().registerEvents(duelManager, this);
        getServer().getPluginManager().registerEvents(npcArenaManager, this);
        getServer().getPluginManager().registerEvents(new NpcListener(npcArenaManager, npcArenaKey), this);
        getServer().getPluginManager().registerEvents(cosmeticsManager, this);
        getServer().getPluginManager().registerEvents(cosmeticsMenu, this);
        getServer().getPluginManager().registerEvents(
                new LobbyInventoryListener(getConfig().getString("lobby.world", "lobby")), this);
        getServer().getPluginManager().registerEvents(new AdventureEnforcer(), this);

        for (String command : new String[]{"duel", "duelarena", "getspell", "magictoggle", "duelnpc", "leaderboard"}) {
            if (getCommand(command) != null) {
                getCommand(command).setTabCompleter(this);
            }
        }
    }

    @Override
    public void onDisable() {
        getLogger().info("Magic plugin disabled!");
        if (wizardModelManager != null) {
            // Never let duel models persist onto players across a restart.
            wizardModelManager.despawnAll();
        }
        if (arenaManager != null) {
            arenaManager.save();
        }
        if (leaderboardManager != null) {
            leaderboardManager.save();
        }
        if (cosmeticsManager != null) {
            cosmeticsManager.save();
        }
        if (resourcePackServer != null) {
            resourcePackServer.stop();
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
            case "duelnpc":
                return handleDuelNpc(sender, args);
            case "leaderboard":
                return handleLeaderboard(sender);
            case "magicmodels":
                return handleMagicModels(sender);
            case "logo":
                return handleLogo(sender, args);
            case "daily":
                // Admin/testing shortcut - players claim at the physical chest.
                if (sender instanceof Player player) {
                    cosmeticsManager.startDaily(player);
                } else {
                    sender.sendMessage("§cOnly players can open the daily chest.");
                }
                return true;
            case "cosmetics":
                if (sender instanceof Player player) {
                    cosmeticsMenu.open(player);
                } else {
                    sender.sendMessage("§cOnly players can open the cosmetics menu.");
                }
                return true;
            case "dailytime":
                return handleDailyTime(sender, args);
            case "dailychest":
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cOnly players can use this command.");
                    return true;
                }
                if (args.length == 1 && args[0].equalsIgnoreCase("remove")) {
                    player.sendMessage("§7Removed " + cosmeticsManager.removeChestsNear(player)
                            + " daily chest(s) within 20 blocks.");
                } else {
                    cosmeticsManager.spawnChest(player);
                }
                return true;
            default:
                return false;
        }
    }

    /**
     * Spawns (or removes) a flat logo display: an ItemDisplay entity showing a resource-pack
     * sprite ("magic:logo_<name>"), centered on the player and rotated to face the way
     * they're looking, scaled to any requested size. Logos are declared in config.yml under
     * "logos" - adding a new one means dropping logo_<name>.png + model/item json into the
     * resource pack and listing it there; no code changes.
     */
    private boolean handleLogo(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.logo")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cOnly players can use this command.");
            return true;
        }
        var logosSection = getConfig().getConfigurationSection("logos");
        java.util.Set<String> names = logosSection != null ? logosSection.getKeys(false) : java.util.Set.of();
        if (args.length < 1) {
            player.sendMessage("§cUsage: /logo <" + String.join("|", names) + "|remove> [sizeInBlocks]");
            return true;
        }

        NamespacedKey logoKey = new NamespacedKey(this, "logo_display");
        if (args[0].equalsIgnoreCase("remove")) {
            int removed = 0;
            for (org.bukkit.entity.ItemDisplay display : player.getWorld().getNearbyEntitiesByType(
                    org.bukkit.entity.ItemDisplay.class, player.getLocation(), 100)) {
                if (display.getPersistentDataContainer().has(logoKey, PersistentDataType.STRING)) {
                    display.remove();
                    removed++;
                }
            }
            player.sendMessage("§7Removed " + removed + " logo display(s) within 100 blocks.");
            return true;
        }

        String name = args[0].toLowerCase();
        if (!names.contains(name)) {
            player.sendMessage("§cUnknown logo '" + args[0] + "'. Available: " + String.join(", ", names));
            return true;
        }
        double size = 4.0;
        if (args.length >= 2) {
            try {
                size = Double.parseDouble(args[1]);
            } catch (NumberFormatException e) {
                player.sendMessage("§cInvalid size '" + args[1] + "'.");
                return true;
            }
        }
        double aspect = getConfig().getDouble("logos." + name + ".aspect", 1.0);

        ItemStack item = new ItemStack(org.bukkit.Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey(this, "logo_" + name));
            item.setItemMeta(meta);
        }

        Location eye = player.getEyeLocation();
        float scaleX = (float) (size * aspect);
        float scaleY = (float) size;
        ItemStack finalItem = item;
        player.getWorld().spawn(eye, org.bukkit.entity.ItemDisplay.class, display -> {
            display.setItemStack(finalItem);
            display.setItemDisplayTransform(
                    org.bukkit.entity.ItemDisplay.ItemDisplayTransform.FIXED);
            display.setRotation(eye.getYaw(), eye.getPitch());
            display.setTransformation(new org.bukkit.util.Transformation(
                    new org.joml.Vector3f(0, 0, 0),
                    new org.joml.Quaternionf(),
                    new org.joml.Vector3f(scaleX, scaleY, 1.0f),
                    new org.joml.Quaternionf()));
            display.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
            display.setViewRange(2.0f);
            display.getPersistentDataContainer().set(logoKey, PersistentDataType.STRING, name);
        });
        player.sendMessage("§aSpawned logo '" + name + "' at " + (int) size + " blocks. Use /logo remove to clear.");
        return true;
    }

    /**
     * Views or changes how long players wait between daily chests. Accepts plain seconds
     * or a suffixed duration (30s, 15m, 6h, 2d); persisted to config.yml.
     */
    private boolean handleDailyTime(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.dailytime")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage("§7Daily chest cooldown is currently §e"
                    + CosmeticsManager.formatDuration(cosmeticsManager.getCooldownSeconds() * 1000L)
                    + "§7. Change it with /dailytime <30s|15m|6h|2d>");
            return true;
        }
        String raw = args[0].toLowerCase();
        long multiplier = switch (raw.charAt(raw.length() - 1)) {
            case 's' -> 1L;
            case 'm' -> 60L;
            case 'h' -> 3600L;
            case 'd' -> 86400L;
            default -> 0L;
        };
        String number = multiplier == 0 ? raw : raw.substring(0, raw.length() - 1);
        if (multiplier == 0) multiplier = 1L; // bare number = seconds
        try {
            long seconds = Long.parseLong(number) * multiplier;
            cosmeticsManager.setCooldownSeconds(seconds);
            sender.sendMessage("§aDaily chest cooldown set to §e"
                    + CosmeticsManager.formatDuration(seconds * 1000L) + "§a.");
        } catch (NumberFormatException e) {
            sender.sendMessage("§cInvalid duration '" + args[0] + "'. Try 30s, 15m, 6h or 2d.");
        }
        return true;
    }

    private int convertArmatures() {
        File modelsFolder = new File(getDataFolder().getParentFile(), "BetterModel" + File.separator + "models");
        return ArmatureConverter.convertFolder(modelsFolder, getLogger());
    }

    /**
     * Converts Blockbench armature rigs in BetterModel's models folder into groups it can
     * import, then reloads BetterModel. Lets a freshly saved armature-rigged .bbmodel be
     * picked up mid-session without a server restart (a plain /bm reload isn't enough,
     * since BetterModel would import the unconverted file).
     */
    private boolean handleMagicModels(CommandSender sender) {
        if (!sender.hasPermission("magic.command.magicmodels")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (wizardModelManager == null) {
            sender.sendMessage("§cThe BetterModel plugin isn't installed/enabled.");
            return true;
        }
        int converted = convertArmatures();
        sender.sendMessage(converted > 0
                ? "§aConverted armature rigs in " + converted + " model file(s). Reloading BetterModel..."
                : "§7No armature rigs found to convert. Reloading BetterModel anyway...");
        boolean success = BetterModelReloader.reload();
        sender.sendMessage(success ? "§aBetterModel reloaded." : "§cBetterModel reload failed - check the console.");
        return true;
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
        player.sendMessage("§6Hit charges: " + magicPlayer.getHitCharges() + " §7(earned by landing hits, spent on heal/blink)");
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

    /**
     * Admin command, repurposed from the old mana system: sets a player's hit-charge count
     * (the currency earned by landing hits and spent on heal/blink).
     */
    private boolean handleSetMana(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.setmana")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (args.length != 2) {
            sender.sendMessage("§cUsage: /setmana <player> <hitCharges>");
            return true;
        }
        Player target = getServer().getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage("§cPlayer not found.");
            return true;
        }
        try {
            int amount = Integer.parseInt(args[1]);
            MagicPlayer magicPlayer = playerManager.getMagicPlayer(target);
            if (magicPlayer == null) {
                sender.sendMessage("§cTarget player's magic data not found. Please ask them to relog.");
                return true;
            }
            magicPlayer.setHitCharges(amount);
            sender.sendMessage("§aSet " + target.getName() + "'s hit charges to " + amount + ".");
            target.sendMessage("§aYour hit charges were set to " + amount + " by an admin.");
        } catch (NumberFormatException e) {
            sender.sendMessage("§cInvalid amount.");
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
        if (args.length == 1 && args[0].equalsIgnoreCase("zombies")) {
            boolean nowEnabled = !treatZombiesAsPlayers.get();
            treatZombiesAsPlayers.set(nowEnabled);
            sender.sendMessage(nowEnabled
                    ? "§aZombies will now be treated as valid fireball targets."
                    : "§7Zombies will no longer be treated as valid fireball targets.");
            return true;
        }
        sender.sendMessage("§cUsage: /magictoggle zombies");
        return true;
    }

    /**
     * Spawns a queue NPC for the given arena. Right-clicking it drops a player into a free
     * instance of that arena; once two players are waiting in the same instance, DuelManager
     * auto-starts a duel between them. If every instance is occupied, NpcArenaManager clones
     * a fresh one from the base arena's world on demand.
     */
    private boolean handleDuelNpc(CommandSender sender, String[] args) {
        if (!sender.hasPermission("magic.command.duelnpc")) {
            sender.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cOnly players can use this command.");
            return true;
        }
        if (args.length != 2 || !args[0].equalsIgnoreCase("summon")) {
            player.sendMessage("§cUsage: /duelnpc summon <arenaName>");
            return true;
        }

        String arenaName = args[1];
        if (arenaManager.getArena(arenaName) == null) {
            if (Bukkit.getWorld(arenaName) == null && !multiverseHook.isManagedWorld(arenaName)) {
                player.sendMessage("§cNo arena or world named '" + arenaName + "' exists. Either create the arena "
                        + "first with /duelarena create " + arenaName + " <world>, or make sure a world named '"
                        + arenaName + "' exists.");
                return true;
            }
            arenaManager.createArena(arenaName, arenaName);
        }
        npcArenaManager.registerBaseArena(arenaName);

        ArmorStand stand = player.getWorld().spawn(player.getLocation(), ArmorStand.class);
        stand.setInvulnerable(true);
        stand.setCustomName("§bDuel Queue: " + arenaName);
        stand.setCustomNameVisible(true);
        stand.getPersistentDataContainer().set(npcArenaKey, PersistentDataType.STRING, arenaName);

        player.sendMessage("§aSpawned a duel queue NPC for arena '" + arenaName + "'. Right-clicking it queues "
                + "players and auto-starts a duel once two are waiting; extra arena instances are cloned on demand.");
        return true;
    }

    private boolean handleLeaderboard(CommandSender sender) {
        List<Map.Entry<UUID, LeaderboardManager.PlayerRecord>> top = leaderboardManager.getTop(10);
        if (top.isEmpty()) {
            sender.sendMessage("§7No duels have been recorded yet.");
            return true;
        }
        sender.sendMessage("§b--- Duel Leaderboard ---");
        int rank = 1;
        for (Map.Entry<UUID, LeaderboardManager.PlayerRecord> entry : top) {
            LeaderboardManager.PlayerRecord record = entry.getValue();
            sender.sendMessage("§7#" + rank + " §f" + record.getName() + " §a" + record.getWins() + "W §c"
                    + record.getLosses() + "L");
            rank++;
        }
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
            case "duelnpc":
                if (args.length == 1) {
                    options.add("summon");
                } else if (args.length == 2 && args[0].equalsIgnoreCase("summon")) {
                    options.addAll(arenaManager.getArenaNames());
                    for (World world : getServer().getWorlds()) {
                        options.add(world.getName());
                    }
                }
                break;
            default:
                break;
        }
        String current = args.length > 0 ? args[args.length - 1].toLowerCase() : "";
        return options.stream().filter(o -> o.toLowerCase().startsWith(current)).collect(Collectors.toList());
    }
}
