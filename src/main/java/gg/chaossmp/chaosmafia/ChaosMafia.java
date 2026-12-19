package gg.chaossmp.chaosmafia;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public final class ChaosMafia extends JavaPlugin implements Listener, CommandExecutor {

    private final Set<UUID> bots = new HashSet<>();
    private final Map<UUID, UUID> comboTargets = new HashMap<>();
    private final Map<UUID, Long> attackCooldowns = new HashMap<>();
    private final Map<UUID, Long> pearlCooldowns = new HashMap<>();

    private final Map<UUID, ItemStack[]> stagedArmor = new HashMap<>();
    private final Map<UUID, ItemStack> stagedSword = new HashMap<>();
    private final Map<UUID, ItemStack> stagedShield = new HashMap<>();

    private final Map<UUID, Integer> goldenApples = new HashMap<>();
    private final Map<UUID, Integer> enderPearls = new HashMap<>();

    private UUID leaderUUID;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        getServer().getPluginManager().registerEvents(this, this);

        Objects.requireNonNull(getCommand("chaosmafia"))
                .setExecutor(this);

        loadLeader();

        startBotController();

        getLogger().info("ChaosMafia успешно запущен.");
    }

    @Override
    public void onDisable() {
        for (UUID uuid : bots) {
            Entity entity = Bukkit.getEntity(uuid);

            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }

        bots.clear();
        comboTargets.clear();
    }

    private void loadLeader() {
        String name = getConfig().getString(
                "settings.leader",
                "agera_orix2"
        );

        Player player = Bukkit.getPlayerExact(name);

        leaderUUID = player != null ? player.getUniqueId() : null;
    }

    private Player getLeader() {
        if (leaderUUID != null) {
            Player player = Bukkit.getPlayer(leaderUUID);

            if (player != null) {
                return player;
            }
        }

        String name = getConfig().getString(
                "settings.leader",
                "agera_orix2"
        );

        return Bukkit.getPlayerExact(name);
    }

    private boolean isLeader(Player player) {
        return player.getName().equalsIgnoreCase(
                getConfig().getString("settings.leader", "agera_orix2")
        );
    }

    private boolean canManage(Player player) {
        return player.isOp() || isLeader(player);
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private void message(CommandSender sender, String text) {
        sender.sendMessage(
                color(getConfig().getString(
                        "messages.prefix",
                        "&8[&cCHAOSMAFIA&8] &7» "
                ) + text)
        );
    }

    private void configuredMessage(CommandSender sender, String path) {
        message(sender, getConfig().getString(
                "messages." + path,
                "&cОшибка."
        ));
    }

    // =====================================================
    // COMMANDS
    // =====================================================

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {

        if (!(sender instanceof Player player)) {
            sender.sendMessage("Эту команду может использовать только игрок.");
            return true;
        }

        if (args.length == 0) {
            showInfo(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("info")) {
            showInfo(player);
            return true;
        }

        if (sub.equals("leader")) {
            if (!player.getName().equalsIgnoreCase("agera_orix2")) {
                configuredMessage(player, "no-permission");
                return true;
            }

            if (args.length < 2) {
                message(player, "&cИспользование: /chaosmafia leader <ник>");
                return true;
            }

            String newLeader = args[1];

            getConfig().set("settings.leader", newLeader);
            saveConfig();

            Player online = Bukkit.getPlayerExact(newLeader);

            leaderUUID = online != null ? online.getUniqueId() : null;

            message(player, "&aНовый лидер Красной мафии: &f" + newLeader);
            return true;
        }

        if (!canManage(player)) {
            configuredMessage(player, "no-permission");
            return true;
        }

        switch (sub) {

            case "bot" -> handleBotCommand(player, args);

            case "add" -> addMember(player, args);

            case "off" -> removeMember(player, args);

            case "list" -> showMembers(player);

            case "inv" -> handleInvisibility(player, args);

            default -> configuredMessage(player, "unknown-command");
        }

        return true;
    }

    // =====================================================
    // BOT COMMANDS
    // =====================================================

    private void handleBotCommand(Player player, String[] args) {

        if (args.length < 2) {
            message(player, "&cИспользование: /chaosmafia bot add/clear");
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);

        if (action.equals("add")) {

            if (args.length < 3) {
                message(player, "&cИспользование: /chaosmafia bot add <0-10000>");
                return;
            }

            int amount;

            try {
                amount = Integer.parseInt(args[2]);
            } catch (NumberFormatException exception) {
                message(player, "&cВведите число.");
                return;
            }

            int max = getConfig().getInt("bots.max-count", 10000);

            if (amount < 0 || amount > max) {
                message(player, "&cДопустимое количество: 0-" + max);
                return;
            }

            if (amount == 0) {
                message(player, "&cКоличество должно быть больше нуля.");
                return;
            }

            int created = spawnBots(player, amount);

            message(player, "&aСоздано ботов: &f" + created);
            return;
        }

        if (action.equals("clear")) {

            if (args.length < 3) {
                message(player, "&cИспользование: /chaosmafia bot clear <количество>");
                return;
            }

            int amount;

            try {
                amount = Integer.parseInt(args[2]);
            } catch (NumberFormatException exception) {
                message(player, "&cВведите число.");
                return;
            }

            if (amount < 0) {
                message(player, "&cЧисло не может быть отрицательным.");
                return;
            }

            int removed = clearBots(amount);

            message(player, "&eУдалено ботов: &f" + removed);
            return;
        }

        if (action.equals("armor")
                || action.equals("sword")
                || action.equals("shield")) {

            handleEquipment(player, action, args);
            return;
        }

        configuredMessage(player, "unknown-command");
    }

    private int spawnBots(Player player, int amount) {

        int created = 0;

        int current = bots.size();

        int max = getConfig().getInt("bots.max-count", 10000);

        if (current >= max) {
            return 0;
        }

        amount = Math.min(amount, max - current);

        for (int i = 0; i < amount; i++) {

            int row = i / 5;
            int column = i % 5;

            Location location = player.getLocation().clone();

            Vector right = player.getLocation()
                    .getDirection()
                    .crossProduct(new Vector(0, 1, 0))
                    .normalize();

            Vector behind = player.getLocation()
                    .getDirection()
                    .multiply(-1);

            location.add(behind.multiply(3 + row * 2));
            location.add(right.multiply((column - 2) * 2));

            Zombie bot = player.getWorld().spawn(
                    location,
                    Zombie.class
            );

            bot.setAdult();
            bot.setAI(false);
            bot.setSilent(true);
            bot.setPersistent(true);
            bot.setCanPickupItems(false);
            bot.setCustomName(color("&cКрасная мафия"));
            bot.setCustomNameVisible(false);
            bot.setInvisible(true);

            double health = getConfig().getDouble("bots.health", 12.0);

            bot.setMaxHealth(health);
            bot.setHealth(health);

            EntityEquipment equipment = bot.getEquipment();

            if (equipment != null) {
                equipment.setItemInMainHand(getSavedItem("bots.equipment.sword"));
                equipment.setItemInOffHand(getSavedItem("bots.equipment.shield"));

                List<?> armor = getConfig().getList("bots.equipment.armor");

                if (armor != null && armor.size() == 4) {
                    ItemStack[] items = new ItemStack[4];

                    for (int j = 0; j < 4; j++) {
                        Object object = armor.get(j);

                        if (object instanceof ItemStack item) {
                            items[j] = item.clone();
                        }
                    }

                    equipment.setArmorContents(items);
                }
            }

            bots.add(bot.getUniqueId());

            goldenApples.put(
                    bot.getUniqueId(),
                    getConfig().getInt("bots.healing.golden-apples", 256)
            );

            enderPearls.put(
                    bot.getUniqueId(),
                    getConfig().getInt("bots.enderpearls.amount", 128)
            );

            created++;

            // Ограничиваем нагрузку на сервер.
            if (created >= 100) {
                break;
            }
        }

        return created;
    }

    private ItemStack getSavedItem(String path) {
        Object object = getConfig().get(path);

        if (object instanceof ItemStack item) {
            return item.clone();
        }

        return null;
    }

    private int clearBots(int amount) {

        int removed = 0;

        Iterator<UUID> iterator = bots.iterator();

        while (iterator.hasNext()) {

            UUID uuid = iterator.next();

            Entity entity = Bukkit.getEntity(uuid);

            if (entity != null) {
                entity.remove();
            }

            comboTargets.remove(uuid);
            goldenApples.remove(uuid);
            enderPearls.remove(uuid);
            attackCooldowns.remove(uuid);
            pearlCooldowns.remove(uuid);

            iterator.remove();

            removed++;

            if (amount != 0 && removed >= amount) {
                break;
            }
        }

        return removed;
    }

    // =====================================================
    // EQUIPMENT
    // =====================================================

    private void handleEquipment(
            Player player,
            String type,
            String[] args
    ) {

        if (args.length < 3) {
            message(player, "&cИспользование: /chaosmafia bot "
                    + type + " add/safe/clear");
            return;
        }

        String action = args[2].toLowerCase(Locale.ROOT);

        UUID uuid = player.getUniqueId();

        switch (type) {

            case "armor" -> {

                if (action.equals("add")) {

                    stagedArmor.put(
                            uuid,
                            player.getInventory().getArmorContents()
                    );

                    configuredMessage(player, "staged");
                    return;
                }

                if (action.equals("safe")) {

                    ItemStack[] armor = stagedArmor.remove(uuid);

                    if (armor == null) {
                        configuredMessage(player, "no-staged");
                        return;
                    }

                    getConfig().set("bots.equipment.armor",
                            Arrays.asList(armor));

                    saveConfig();

                    configuredMessage(player, "saved");
                    return;
                }

                if (action.equals("clear")) {

                    getConfig().set("bots.equipment.armor", new ArrayList<>());
                    saveConfig();

                    configuredMessage(player, "cleared");
                    return;
                }
            }

            case "sword" -> {

                if (action.equals("add")) {

                    ItemStack item = player.getInventory().getItemInMainHand();

                    if (item.getType().isAir()) {
                        message(player, "&cВозьмите меч в руку.");
                        return;
                    }

                    stagedSword.put(uuid, item.clone());

                    configuredMessage(player, "staged");
                    return;
                }

                if (action.equals("safe")) {

                    ItemStack item = stagedSword.remove(uuid);

                    if (item == null) {
                        configuredMessage(player, "no-staged");
                        return;
                    }

                    getConfig().set("bots.equipment.sword", item);
                    saveConfig();

                    configuredMessage(player, "saved");
                    return;
                }

                if (action.equals("clear")) {

                    getConfig().set("bots.equipment.sword", null);
                    saveConfig();

                    configuredMessage(player, "cleared");
                    return;
                }
            }

            case "shield" -> {

                if (action.equals("add")) {

                    ItemStack item = player.getInventory().getItemInMainHand();

                    if (item.getType() != Material.SHIELD) {
                        message(player, "&cВозьмите щит в руку.");
                        return;
                    }

                    stagedShield.put(uuid, item.clone());

                    configuredMessage(player, "staged");
                    return;
                }

                if (action.equals("safe")) {

                    ItemStack item = stagedShield.remove(uuid);

                    if (item == null) {
                        configuredMessage(player, "no-staged");
                        return;
                    }

                    getConfig().set("bots.equipment.shield", item);
                    saveConfig();

                    configuredMessage(player, "saved");
                    return;
                }

                if (action.equals("clear")) {

                    getConfig().set("bots.equipment.shield", null);
                    saveConfig();

                    configuredMessage(player, "cleared");
                    return;
                }
            }
        }

        configuredMessage(player, "unknown-command");
    }

    // =====================================================
    // MEMBERS
    // =====================================================

    private void addMember(Player player, String[] args) {

        if (args.length < 2) {
            message(player, "&cИспользование: /chaosmafia add <ник>");
            return;
        }

        String name = args[1];

        List<String> members = getConfig().getStringList("members.players");

        if (members.stream().anyMatch(s -> s.equalsIgnoreCase(name))) {
            message(player, "&cИгрок уже находится в списке.");
            return;
        }

        members.add(name);

        getConfig().set("members.players", members);
        saveConfig();

        Player target = Bukkit.getPlayerExact(name);

        if (target != null) {
            applyInvisibility(target);
        }

        configuredMessage(player, "player-added");
    }

    private void removeMember(Player player, String[] args) {

        if (args.length < 2) {
            message(player, "&cИспользование: /chaosmafia off <ник>");
            return;
        }

        String name = args[1];

        List<String> members = getConfig().getStringList("members.players");

        boolean removed = members.removeIf(
                s -> s.equalsIgnoreCase(name)
        );

        if (!removed) {
            message(player, "&cИгрока нет в списке.");
            return;
        }

        getConfig().set("members.players", members);
        saveConfig();

        Player target = Bukkit.getPlayerExact(name);

        if (target != null) {
            target.removePotionEffect(PotionEffectType.INVISIBILITY);
        }

        configuredMessage(player, "player-removed");
    }

    private void showMembers(Player player) {

        List<String> members = getConfig().getStringList("members.players");

        message(player, "&6Участники Красной мафии:");

        if (members.isEmpty()) {
            message(player, "&7Список пуст.");
            return;
        }

        for (String member : members) {
            message(player, "&c- &f" + member);
        }
    }

    // =====================================================
    // INVISIBILITY
    // =====================================================

    private void handleInvisibility(Player player, String[] args) {

        if (args.length < 3) {
            message(player, "&cИспользование: /chaosmafia inv on/off <ник>");
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        String name = args[2];

        List<String> members = getConfig().getStringList("members.players");

        boolean exists = members.stream().anyMatch(
                s -> s.equalsIgnoreCase(name)
        );

        if (!exists) {
            message(player, "&cИгрок не состоит в Красной мафии.");
            return;
        }

        Player target = Bukkit.getPlayerExact(name);

        if (target == null) {
            message(player, "&cИгрок должен быть онлайн.");
            return;
        }

        String path = "members.invisibility." + name;

        if (action.equals("on")) {

            getConfig().set(path, true);
            saveConfig();

            applyInvisibility(target);

            message(player, "&aНевидимость включена для &f" + name);
            return;
        }

        if (action.equals("off")) {

            getConfig().set(path, false);
            saveConfig();

            target.removePotionEffect(PotionEffectType.INVISIBILITY);

            message(player, "&eНевидимость отключена для &f" + name);
            return;
        }

        configuredMessage(player, "unknown-command");
    }

    private void applyInvisibility(Player player) {

        player.addPotionEffect(
                new PotionEffect(
                        PotionEffectType.INVISIBILITY,
                        Integer.MAX_VALUE,
                        0,
                        false,
                        false,
                        false
                )
        );
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {

        Player player = event.getPlayer();

        List<String> members = getConfig().getStringList("members.players");

        boolean member = members.stream().anyMatch(
                s -> s.equalsIgnoreCase(player.getName())
        );

        if (!member) {
            return;
        }

        boolean enabled = getConfig().getBoolean(
                "members.invisibility." + player.getName(),
                getConfig().getBoolean("members.invisibility-default", true)
        );

        if (enabled) {
            applyInvisibility(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Временные данные экипировки сохраняются только в памяти.
    }

    // =====================================================
    // COMBAT EVENTS
    // =====================================================

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {

        Entity victim = event.getEntity();
        Entity damager = event.getDamager();

        Player leader = getLeader();

        if (leader == null) {
            return;
        }

        // Кто-то атаковал лидера.
        if (victim.getUniqueId().equals(leader.getUniqueId())) {

            LivingEntity attacker = getLivingAttacker(damager);

            if (attacker != null) {
                setComboTarget(attacker);
            }

            return;
        }

        // Лидер атаковал игрока.
        if (damager.getUniqueId().equals(leader.getUniqueId())) {

            if (victim instanceof LivingEntity target) {
                setComboTarget(target);
            }

            return;
        }

        // Игрок атаковал бота.
        if (bots.contains(victim.getUniqueId())) {

            LivingEntity attacker = getLivingAttacker(damager);

            if (attacker != null) {
                setComboTarget(attacker);
            }
        }
    }

    private LivingEntity getLivingAttacker(Entity entity) {

        if (entity instanceof LivingEntity living) {
            return living;
        }

        if (entity instanceof Projectile projectile) {

            Object shooter = projectile.getShooter();

            if (shooter instanceof LivingEntity living) {
                return living;
            }
        }

        return null;
    }

    private void setComboTarget(LivingEntity target) {

        if (!getConfig().getBoolean("bots.combo-mode", true)) {
            return;
        }

        for (UUID uuid : bots) {
            comboTargets.put(uuid, target.getUniqueId());
        }
    }

    @EventHandler
    public void onBotDeath(EntityDeathEvent event) {

        UUID uuid = event.getEntity().getUniqueId();

        if (!bots.remove(uuid)) {
            return;
        }

        comboTargets.remove(uuid);
        goldenApples.remove(uuid);
        enderPearls.remove(uuid);
        attackCooldowns.remove(uuid);
        pearlCooldowns.remove(uuid);
    }

    // =====================================================
    // BOT CONTROLLER
    // =====================================================

    private void startBotController() {

        new BukkitRunnable() {

            @Override
            public void run() {

                Player leader = getLeader();

                if (leader == null || !leader.isOnline()) {
                    return;
                }

                Iterator<UUID> iterator = bots.iterator();

                while (iterator.hasNext()) {

                    UUID uuid = iterator.next();

                    Entity entity = Bukkit.getEntity(uuid);

                    if (!(entity instanceof Zombie bot) || !bot.isValid()) {
                        iterator.remove();
                        continue;
                    }

                    if (!bot.getWorld().equals(leader.getWorld())) {
                        continue;
                    }

                    bot.setInvisible(true);

                    LivingEntity target = getComboTarget(uuid);

                    if (target != null && target.isValid()) {

                        fight(bot, target, leader);
                        continue;
                    }

                    followLeader(bot, leader);

                    healBot(bot, uuid);

                    usePearl(bot, uuid, leader);
                }
            }

        }.runTaskTimer(this, 1L, 5L);
    }

    private LivingEntity getComboTarget(UUID uuid) {

        UUID targetUUID = comboTargets.get(uuid);

        if (targetUUID == null) {
            return null;
        }

        Entity entity = Bukkit.getEntity(targetUUID);

        if (entity instanceof LivingEntity living && living.isValid()) {
            return living;
        }

        return null;
    }

    // =====================================================
    // FOLLOW AND FORMATION
    // =====================================================

    private void followLeader(Zombie bot, Player leader) {

        int index = new ArrayList<>(bots).indexOf(bot.getUniqueId());

        if (index < 0) {
            return;
        }

        int row = index / 5;
        int column = index % 5;

        Vector direction = leader.getLocation().getDirection().setY(0);

        if (direction.lengthSquared() < 0.001) {
            return;
        }

        direction.normalize();

        Vector right = direction.clone()
                .crossProduct(new Vector(0, 1, 0))
                .normalize();

        Vector destination = leader.getLocation().toVector()
                .subtract(direction.clone().multiply(3 + row * 2))
                .add(right.multiply((column - 2) * 2));

        Location target = destination.toLocation(leader.getWorld());

        target.setY(leader.getLocation().getY());

        double distance = bot.getLocation().distance(target);

        if (distance > 1.5) {

            Vector movement = target.toVector()
                    .subtract(bot.getLocation().toVector())
                    .normalize();

            double speed = Math.min(
                    0.35,
                    0.12 + distance * 0.025
            );

            bot.setVelocity(
                    movement.multiply(speed)
                            .setY(Math.max(-0.1, Math.min(0.25,
                                    movement.getY() * 0.2)))
            );
        } else {
            bot.setVelocity(new Vector(0, bot.getVelocity().getY(), 0));
        }

        bot.setRotation(
                leader.getLocation().getYaw(),
                0
        );
    }

    // =====================================================
    // COMBAT
    // =====================================================

    private void fight(
            Zombie bot,
            LivingEntity target,
            Player leader
    ) {

        if (target.isDead() || !target.isValid()) {
            comboTargets.remove(bot.getUniqueId());
            return;
        }

        if (target.getWorld() != bot.getWorld()) {
            return;
        }

        double distance = bot.getLocation().distance(target.getLocation());

        if (distance > 2.5) {

            Vector movement = target.getLocation().toVector()
                    .subtract(bot.getLocation().toVector())
                    .normalize();

            bot.setVelocity(movement.multiply(0.32));

        } else {

            long now = System.currentTimeMillis();

            long last = attackCooldowns.getOrDefault(
                    bot.getUniqueId(),
                    0L
            );

            if (now - last >= 1000) {

                double damage = getConfig().getDouble(
                        "bots.damage",
                        2.0
                );

                target.damage(damage, bot);

                attackCooldowns.put(
                        bot.getUniqueId(),
                        now
                );
            }
        }

        bot.setRotation(
                bot.getLocation().getYaw(),
                bot.getLocation().getPitch()
        );

        healBot(bot, bot.getUniqueId());
    }

    // =====================================================
    // HEALING
    // =====================================================

    private void healBot(Zombie bot, UUID uuid) {

        if (!getConfig().getBoolean("bots.healing.enabled", true)) {
            return;
        }

        double threshold = getConfig().getDouble(
                "bots.healing.health-threshold",
                8.0
        );

        if (bot.getHealth() >= threshold) {
            return;
        }

        int apples = goldenApples.getOrDefault(uuid, 0);

        if (apples <= 0) {
            return;
        }

        goldenApples.put(uuid, apples - 1);

        double maxHealth = bot.getMaxHealth();

        bot.setHealth(
                Math.min(maxHealth, bot.getHealth() + 4.0)
        );

        bot.addPotionEffect(
                new PotionEffect(
                        PotionEffectType.REGENERATION,
                        100,
                        1
                )
        );
    }

    // =====================================================
    // ENDER PEARLS
    // =====================================================

    private void usePearl(
            Zombie bot,
            UUID uuid,
            Player leader
    ) {

        if (!getConfig().getBoolean("bots.enderpearls.enabled", true)) {
            return;
        }

        int pearls = enderPearls.getOrDefault(uuid, 0);

        if (pearls <= 0) {
            return;
        }

        double distance = bot.getLocation().distance(leader.getLocation());

        if (distance < 15) {
            return;
        }

        long now = System.currentTimeMillis();

        long last = pearlCooldowns.getOrDefault(uuid, 0L);

        long cooldown = getConfig().getLong(
                "bots.enderpearls.cooldown-seconds",
                15
        ) * 1000L;

        if (now - last < cooldown) {
            return;
        }

        Location destination = leader.getLocation().clone();

        destination.add(
                leader.getLocation().getDirection().multiply(-2)
        );

        if (!destination.getBlock().isPassable()) {
            return;
        }

        bot.teleport(destination);

        enderPearls.put(uuid, pearls - 1);
        pearlCooldowns.put(uuid, now);

        bot.getWorld().spawnParticle(
                Particle.PORTAL,
                bot.getLocation(),
                25,
                0.5,
                0.5,
                0.5,
                0.1
        );
    }

    // =====================================================
    // INFORMATION
    // =====================================================

    private void showInfo(Player player) {

        message(player, "&c&lКРАСНАЯ МАФИЯ");
        message(player, "&7Лидер: &f"
                + getConfig().getString("settings.leader"));

        message(player, "&6Управление ботами:");
        message(player, "&f/chaosmafia bot add <количество>");
        message(player, "&f/chaosmafia bot clear <количество>");
        message(player, "&7Количество 0 при clear удаляет всех ботов.");

        message(player, "&6Экипировка:");
        message(player, "&f/chaosmafia bot armor add");
        message(player, "&f/chaosmafia bot armor safe");
        message(player, "&f/chaosmafia bot armor clear");

        message(player, "&f/chaosmafia bot sword add");
        message(player, "&f/chaosmafia bot sword safe");
        message(player, "&f/chaosmafia bot sword clear");

        message(player, "&f/chaosmafia bot shield add");
        message(player, "&f/chaosmafia bot shield safe");
        message(player, "&f/chaosmafia bot shield clear");

        message(player, "&6Участники:");
        message(player, "&f/chaosmafia add <ник>");
        message(player, "&f/chaosmafia off <ник>");
        message(player, "&f/chaosmafia list");

        message(player, "&6Невидимость:");
        message(player, "&f/chaosmafia inv on <ник>");
        message(player, "&f/chaosmafia inv off <ник>");

        message(player, "&6Лидер:");
        message(player, "&f/chaosmafia leader <ник>");
        message(player, "&7Менять лидера может только agera_orix2.");

        message(player, "&6Дополнительно:");
        message(player, "&f/chaosmafia info");

        message(player, "&7Боты следуют за лидером и защищают его.");
        message(player, "&7При атаке лидера включается режим комбо.");
        message(player, "&7Экипировка сохраняется через add → safe.");
    }
}
