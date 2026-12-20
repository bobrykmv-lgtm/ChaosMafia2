package gg.chaossmp.chaosmafia;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public final class ChaosMafia extends JavaPlugin
        implements Listener, CommandExecutor {

    private final Set<UUID> bots = new LinkedHashSet<>();

    private final Map<UUID, UUID> comboTargets = new HashMap<>();
    private final Map<UUID, Long> attackCooldowns = new HashMap<>();
    private final Map<UUID, Long> pearlCooldowns = new HashMap<>();
    private final Map<UUID, Long> healingCooldowns = new HashMap<>();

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
        for (UUID uuid : new HashSet<>(bots)) {
            Entity entity = Bukkit.getEntity(uuid);

            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }

        bots.clear();
        comboTargets.clear();
        goldenApples.clear();
        enderPearls.clear();
        healingCooldowns.clear();
    }

    // =====================================================
    // LEADER
    // =====================================================

    private void loadLeader() {
        leaderUUID = null;

        String name = getConfig().getString(
                "settings.leader",
                "agera_orix2"
        );

        Player player = Bukkit.getPlayerExact(name);

        if (player != null) {
            leaderUUID = player.getUniqueId();
        }
    }

    private Player getLeader() {
        if (leaderUUID != null) {
            Player player = Bukkit.getPlayer(leaderUUID);

            if (player != null && player.isOnline()) {
                return player;
            }
        }

        String name = getConfig().getString(
                "settings.leader",
                "agera_orix2"
        );

        Player player = Bukkit.getPlayerExact(name);

        if (player != null) {
            leaderUUID = player.getUniqueId();
        }

        return player;
    }

    private boolean isLeader(Player player) {
        return player.getName().equalsIgnoreCase(
                getConfig().getString("settings.leader", "agera_orix2")
        );
    }

    private boolean canManage(Player player) {
        return player.isOp() || isLeader(player);
    }

    // =====================================================
    // MESSAGES
    // =====================================================

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private void message(CommandSender sender, String text) {
        String prefix = getConfig().getString(
                "messages.prefix",
                "&8[&c&lCHAOS&4&lMAFIA&8] &7» "
        );

        sender.sendMessage(color(prefix + text));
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

            leaderUUID = online == null ? null : online.getUniqueId();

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
            message(player, "&cИспользование: /chaosmafia bot <add/clear/armor/sword/shield>");
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);

        if (action.equals("add")) {

            if (args.length < 3) {
                message(player, "&cИспользование: /chaosmafia bot add <количество>");
                return;
            }

            int amount;

            try {
                amount = Integer.parseInt(args[2]);
            } catch (NumberFormatException exception) {
                message(player, "&cВведите корректное число.");
                return;
            }

            int max = getConfig().getInt("bots.max-count", 10000);

            if (amount <= 0 || amount > max) {
                message(player, "&cКоличество должно быть от 1 до " + max);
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
                message(player, "&cВведите корректное число.");
                return;
            }

            if (amount < 0) {
                message(player, "&cКоличество не может быть отрицательным.");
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

    // =====================================================
    // SPAWN BOTS
    // =====================================================

    private int spawnBots(Player player, int amount) {

        int max = getConfig().getInt("bots.max-count", 10000);

        int available = Math.max(0, max - bots.size());

        int requested = Math.min(amount, available);

        if (requested <= 0) {
            return 0;
        }

        int created = 0;

        for (int i = 0; i < requested; i++) {

            int index = bots.size();

            int row = index / 5;
            int column = index % 5;

            Location location = getFormationLocation(
                    player,
                    row,
                    column
            );

            Zombie bot = player.getWorld().spawn(
                    location,
                    Zombie.class
            );

            bot.setAdult();
            bot.setAI(false);
            bot.setGravity(true);
            bot.setSilent(true);
            bot.setPersistent(true);
            bot.setCanPickupItems(false);
            // Боты не толкают друг друга и не образуют стопку.
            bot.setCollidable(false);
            // Повышенная базовая скорость; в бою дополнительно поддерживается fight().
            if (bot.getAttribute(Attribute.MOVEMENT_SPEED) != null) {
                bot.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.42);
            }
            bot.setInvisible(true);
            bot.setCustomName(color("&cКрасная мафия"));
            bot.setCustomNameVisible(false);

            double health = getConfig().getDouble(
                    "bots.health",
                    10.0
            );

            bot.setMaxHealth(health);
            bot.setHealth(health);

            equipBot(bot);

            bots.add(bot.getUniqueId());

            goldenApples.put(
                    bot.getUniqueId(),
                    getConfig().getInt(
                            "bots.healing.golden-apples",
                            256
                    )
            );

            enderPearls.put(
                    bot.getUniqueId(),
                    getConfig().getInt(
                            "bots.enderpearls.amount",
                            128
                    )
            );

            created++;

            // Ограничение одного вызова для защиты сервера.
            if (created >= 100) {
                break;
            }
        }

        return created;
    }

    private Location getFormationLocation(
            Player player,
            int row,
            int column
    ) {

        Vector direction = player.getLocation()
                .getDirection()
                .setY(0);

        if (direction.lengthSquared() < 0.001) {
            direction = new Vector(0, 0, 1);
        }

        direction.normalize();

        Vector right = direction.clone()
                .crossProduct(new Vector(0, 1, 0))
                .normalize();

        Vector position = player.getLocation().toVector()
                .subtract(direction.clone().multiply(3 + row * 2))
                .add(right.multiply((column - 2) * 2));

        Location location = position.toLocation(player.getWorld());

        location.setY(player.getLocation().getY());

        return location;
    }

    private void equipBot(Zombie bot) {

        EntityEquipment equipment = bot.getEquipment();

        if (equipment == null) {
            return;
        }

        equipment.setItemInMainHand(
                getSavedItem("bots.equipment.sword")
        );

        equipment.setItemInOffHand(
                getSavedItem("bots.equipment.shield")
        );

        List<?> armor = getConfig().getList(
                "bots.equipment.armor"
        );

        if (armor != null && armor.size() == 4) {

            ItemStack[] items = new ItemStack[4];

            for (int i = 0; i < 4; i++) {

                Object object = armor.get(i);

                if (object instanceof ItemStack item) {
                    items[i] = item.clone();
                }
            }

            equipment.setArmorContents(items);
        }

        // Ресурсы будут выпадать через обработчик смерти.
        equipment.setHelmetDropChance(0);
        equipment.setChestplateDropChance(0);
        equipment.setLeggingsDropChance(0);
        equipment.setBootsDropChance(0);
        equipment.setItemInMainHandDropChance(0);
        equipment.setItemInOffHandDropChance(0);
    }

    private ItemStack getSavedItem(String path) {
        Object object = getConfig().get(path);

        if (object instanceof ItemStack item) {
            return item.clone();
        }

        return null;
    }

    // =====================================================
    // CLEAR BOTS
    // =====================================================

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
            healingCooldowns.remove(uuid);

            iterator.remove();

            removed++;

            if (amount != 0 && removed >= amount) {
                break;
            }
        }

        return removed;
    }

    // =====================================================
    // EQUIPMENT COMMANDS
    // =====================================================

    private void handleEquipment(
            Player player,
            String type,
            String[] args
    ) {

        if (args.length < 3) {
            message(player, "&cИспользование: /chaosmafia bot "
                    + type + " <add/safe/clear>");
            return;
        }

        String action = args[2].toLowerCase(Locale.ROOT);

        UUID uuid = player.getUniqueId();

        switch (type) {

            case "armor" -> {

                if (action.equals("add")) {

                    ItemStack[] armor = player.getInventory()
                            .getArmorContents();

                    ItemStack[] copy = new ItemStack[armor.length];

                    for (int i = 0; i < armor.length; i++) {
                        copy[i] = armor[i] == null
                                ? null
                                : armor[i].clone();
                    }

                    stagedArmor.put(uuid, copy);

                    configuredMessage(player, "staged");
                    return;
                }

                if (action.equals("safe")) {

                    ItemStack[] armor = stagedArmor.remove(uuid);

                    if (armor == null) {
                        configuredMessage(player, "no-staged");
                        return;
                    }

                    getConfig().set(
                            "bots.equipment.armor",
                            Arrays.asList(armor)
                    );

                    saveConfig();

                    configuredMessage(player, "saved");
                    return;
                }

                if (action.equals("clear")) {

                    getConfig().set(
                            "bots.equipment.armor",
                            new ArrayList<>()
                    );

                    saveConfig();

                    configuredMessage(player, "cleared");
                    return;
                }
            }

            case "sword" -> {

                if (action.equals("add")) {

                    ItemStack item = player.getInventory()
                            .getItemInMainHand();

                    if (item.getType().isAir()) {
                        message(player, "&cВозьмите предмет в руку.");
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

                    getConfig().set(
                            "bots.equipment.sword",
                            item
                    );

                    saveConfig();

                    configuredMessage(player, "saved");
                    return;
                }

                if (action.equals("clear")) {

                    getConfig().set(
                            "bots.equipment.sword",
                            null
                    );

                    saveConfig();

                    configuredMessage(player, "cleared");
                    return;
                }
            }

            case "shield" -> {

                if (action.equals("add")) {

                    ItemStack item = player.getInventory()
                            .getItemInMainHand();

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

                    getConfig().set(
                            "bots.equipment.shield",
                            item
                    );

                    saveConfig();

                    configuredMessage(player, "saved");
                    return;
                }

                if (action.equals("clear")) {

                    getConfig().set(
                            "bots.equipment.shield",
                            null
                    );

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

        List<String> members = getConfig()
                .getStringList("members.players");

        if (members.stream().anyMatch(
                s -> s.equalsIgnoreCase(name)
        )) {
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

        List<String> members = getConfig()
                .getStringList("members.players");

        boolean removed = members.removeIf(
                s -> s.equalsIgnoreCase(name)
        );

        if (!removed) {
            message(player, "&cИгрока нет в списке.");
            return;
        }

        getConfig().set("members.players", members);
        getConfig().set("members.invisibility." + name, null);

        saveConfig();

        Player target = Bukkit.getPlayerExact(name);

        if (target != null) {
            target.removePotionEffect(
                    PotionEffectType.INVISIBILITY
            );
        }

        configuredMessage(player, "player-removed");
    }

    private void showMembers(Player player) {

        List<String> members = getConfig()
                .getStringList("members.players");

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
            message(player, "&cИспользование: /chaosmafia inv <on/off> <ник>");
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        String name = args[2];

        List<String> members = getConfig()
                .getStringList("members.players");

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

            target.removePotionEffect(
                    PotionEffectType.INVISIBILITY
            );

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

        List<String> members = getConfig()
                .getStringList("members.players");

        boolean member = members.stream().anyMatch(
                s -> s.equalsIgnoreCase(player.getName())
        );

        if (!member) {
            return;
        }

        boolean enabled = getConfig().getBoolean(
                "members.invisibility." + player.getName(),
                getConfig().getBoolean(
                        "members.invisibility-default",
                        true
                )
        );

        if (enabled) {
            applyInvisibility(player);
        }
    }

    // =====================================================
    // COMBAT EVENTS
    // =====================================================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {

        // Урон от наших ботов задаётся конфигурацией, а не ванильным уроном зомби.
        if (bots.contains(event.getDamager().getUniqueId())) {
            // Минимум 6 единиц урона (3 сердца); большее значение из конфига сохраняется.
            event.setDamage(Math.max(6.0, getConfig().getDouble("bots.damage", 6.0)));
            return;
        }

        Player leader = getLeader();
        if (leader == null || !leader.isOnline()) {
            return;
        }

        Entity victim = event.getEntity();
        Entity damager = event.getDamager();

        // Resolve the real attacker. This also handles arrows and other projectiles.
        LivingEntity attacker = getLivingAttacker(damager);

        // Someone successfully hit the configured mafia leader.
        if (victim.getUniqueId().equals(leader.getUniqueId())) {
            if (attacker != null && !isMafiaEntity(attacker, leader)) {
                setComboTarget(attacker);
            }
            return;
        }

        // The configured leader successfully hit someone. For projectiles,
        // the real attacker is the projectile shooter, not the projectile entity.
        if (attacker != null
                && attacker.getUniqueId().equals(leader.getUniqueId())
                && victim instanceof LivingEntity target
                && !isMafiaEntity(target, leader)) {
            setComboTarget(target);
            return;
        }

        // Someone attacked one of our bots.
        if (bots.contains(victim.getUniqueId())
                && attacker != null
                && !isMafiaEntity(attacker, leader)) {
            setComboTarget(attacker);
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

    private boolean isMafiaEntity(LivingEntity entity, Player leader) {

        UUID entityId = entity.getUniqueId();

        if (entityId.equals(leader.getUniqueId()) || bots.contains(entityId)) {
            return true;
        }

        if (entity instanceof Player player) {
            List<String> members = getConfig().getStringList("members.players");
            return members.stream().anyMatch(name ->
                    name.equalsIgnoreCase(player.getName())
            );
        }

        return false;
    }

    private void setComboTarget(LivingEntity target) {

        if (!getConfig().getBoolean("bots.combo-mode", true)) {
            return;
        }

        if (target == null || !target.isValid() || target.isDead()) {
            return;
        }

        Player leader = getLeader();
        if (leader == null || !target.getWorld().equals(leader.getWorld())) {
            return;
        }

        UUID targetId = target.getUniqueId();

        // Every currently registered bot receives the same combat target.
        for (UUID botId : bots) {
            comboTargets.put(botId, targetId);
        }
    }

    // =====================================================
    // BOT DEATH AND DROPS
    // =====================================================

    @EventHandler
    public void onBotDeath(EntityDeathEvent event) {

        UUID uuid = event.getEntity().getUniqueId();

        if (!bots.remove(uuid)) {
            return;
        }

        LivingEntity bot = event.getEntity();

        event.getDrops().clear();

        EntityEquipment equipment = bot.getEquipment();

        if (equipment != null) {

            for (ItemStack item : equipment.getArmorContents()) {

                if (item != null && !item.getType().isAir()) {
                    event.getDrops().add(item.clone());
                }
            }

            ItemStack sword = equipment.getItemInMainHand();

            if (!sword.getType().isAir()) {
                event.getDrops().add(sword.clone());
            }

            ItemStack shield = equipment.getItemInOffHand();

            if (!shield.getType().isAir()) {
                event.getDrops().add(shield.clone());
            }
        }

        // Все оставшиеся золотые яблоки.
        int apples = goldenApples.getOrDefault(uuid, 0);

        addStackedDrops(
                event.getDrops(),
                Material.GOLDEN_APPLE,
                apples,
                64
        );

        // Все оставшиеся эндер-жемчуги.
        int pearls = enderPearls.getOrDefault(uuid, 0);

        addStackedDrops(
                event.getDrops(),
                Material.ENDER_PEARL,
                pearls,
                16
        );

        comboTargets.remove(uuid);
        goldenApples.remove(uuid);
        enderPearls.remove(uuid);
        attackCooldowns.remove(uuid);
        pearlCooldowns.remove(uuid);
        healingCooldowns.remove(uuid);
    }

    private void addStackedDrops(
            List<ItemStack> drops,
            Material material,
            int amount,
            int maxStack
    ) {

        int remaining = amount;

        while (remaining > 0) {

            int stack = Math.min(remaining, maxStack);

            drops.add(new ItemStack(material, stack));

            remaining -= stack;
        }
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

                    if (!(entity instanceof Zombie bot)
                            || !bot.isValid()) {

                        iterator.remove();
                        comboTargets.remove(uuid);
                        goldenApples.remove(uuid);
                        enderPearls.remove(uuid);

                        continue;
                    }

                    if (!bot.getWorld().equals(leader.getWorld())) {
                        continue;
                    }

                    LivingEntity target = getComboTarget(uuid);

                    if (target != null) {
                        fight(bot, target);
                        healBot(bot, uuid);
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

        if (entity instanceof LivingEntity living
                && living.isValid()
                && !living.isDead()) {
            return living;
        }

        comboTargets.remove(uuid);
        return null;
    }

    // =====================================================
    // FORMATION AND MOVEMENT
    // =====================================================

    private void followLeader(Zombie bot, Player leader) {

        // В обычном режиме каждый бот занимает СВОЁ место в строю.
        // Если лидер смотрит на бота, тот останавливается.
        if (isLeaderLookingAtBot(leader, bot)) {
            bot.setTarget(null);
            bot.getPathfinder().stopPathfinding();
            bot.setVelocity(new Vector(0, bot.getVelocity().getY(), 0));
            if (bot.hasAI()) {
                bot.setAI(false);
            }
            return;
        }

        int index = new ArrayList<>(bots).indexOf(bot.getUniqueId());
        if (index < 0) {
            return;
        }

        // Ряд и колонка закреплены за UUID бота, поэтому боты
        // не пытаются прийти в одну общую точку за лидером.
        int row = index / 5;
        int column = index % 5;

        Vector direction = leader.getLocation().getDirection().setY(0);
        if (direction.lengthSquared() < 0.001) {
            direction = new Vector(0, 0, 1);
        }
        direction.normalize();

        Vector right = direction.clone()
                .crossProduct(new Vector(0, 1, 0))
                .normalize();

        Vector destination = leader.getLocation().toVector()
                .subtract(direction.clone().multiply(4.0 + row * 2.5))
                .add(right.multiply((column - 2) * 2.5));

        Location targetLocation = destination.toLocation(leader.getWorld());
        targetLocation.setY(leader.getLocation().getY());

        // Включаем навигацию Minecraft: боты бегут к своим местам,
        // а не скользят по прямой и не собираются в одной точке.
        if (!bot.hasAI()) {
            bot.setAI(true);
        }
        bot.setAware(true);
        bot.setTarget(null);
        bot.setCollidable(false);

        if (bot.getAttribute(Attribute.MOVEMENT_SPEED) != null) {
            bot.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.42);
        }

        double distance = bot.getLocation().distance(targetLocation);
        if (distance > 1.35) {
            bot.getPathfinder().moveTo(targetLocation, 1.25);
        } else {
            bot.getPathfinder().stopPathfinding();
            bot.setVelocity(new Vector(0, bot.getVelocity().getY(), 0));
        }

        bot.setRotation(leader.getLocation().getYaw(), 0);
    }

    private boolean isLeaderLookingAtBot(
            Player leader,
            Zombie bot
    ) {

        if (!leader.getWorld().equals(bot.getWorld())) {
            return false;
        }

        Vector direction = leader.getEyeLocation()
                .getDirection()
                .normalize();

        Vector toBot = bot.getEyeLocation()
                .toVector()
                .subtract(leader.getEyeLocation().toVector());

        double distance = toBot.length();

        if (distance > 20 || distance < 0.1) {
            return false;
        }

        toBot.normalize();

        return direction.dot(toBot) > 0.96;
    }

    // =====================================================
    // COMBAT
    // =====================================================

    private void fight(
            Zombie bot,
            LivingEntity target
    ) {

        if (!target.isValid() || target.isDead()) {
            comboTargets.remove(bot.getUniqueId());
            bot.setTarget(null);
            bot.setAI(false);
            return;
        }

        if (!target.getWorld().equals(bot.getWorld())) {
            return;
        }

        // В боевом режиме включаем штатный AI зомби.
        // Он использует навигацию Minecraft: обходит препятствия,
        // бежит к цели и атакует её, а не пытается двигаться только по прямой.
        if (!bot.hasAI()) {
            bot.setAI(true);
        }

        // Не даём ботам толкать друг друга, а скорость повышаем именно при погоне.
        bot.setCollidable(false);
        if (bot.getAttribute(Attribute.MOVEMENT_SPEED) != null) {
            bot.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0.42);
        }

        bot.setAware(true);

        // Назначаем цель только при её смене, чтобы не сбрасывать навигацию.
        if (bot.getTarget() == null
                || !bot.getTarget().getUniqueId().equals(target.getUniqueId())) {
            bot.setTarget(target);
        }
    }

    // =====================================================
    // HEALING
    // =====================================================

    private void healBot(Zombie bot, UUID uuid) {

        if (!getConfig().getBoolean(
                "bots.healing.enabled",
                true
        )) {
            return;
        }

        double threshold = getConfig().getDouble(
                "bots.healing.health-threshold",
                5.0
        );

        if (bot.getHealth() >= threshold) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldown = getConfig().getLong(
                "bots.healing.cooldown-seconds",
                8L
        ) * 1000L;

        long lastHeal = healingCooldowns.getOrDefault(uuid, 0L);
        if (now - lastHeal < cooldown) {
            return;
        }

        int apples = goldenApples.getOrDefault(uuid, 0);
        if (apples <= 0) {
            return;
        }

        double healAmount = getConfig().getDouble(
                "bots.healing.heal-amount",
                2.0
        );

        int regenerationTicks = getConfig().getInt(
                "bots.healing.regeneration-duration-ticks",
                40
        );

        int regenerationAmplifier = getConfig().getInt(
                "bots.healing.regeneration-amplifier",
                0
        );

        goldenApples.put(uuid, apples - 1);
        healingCooldowns.put(uuid, now);

        bot.setHealth(Math.min(
                bot.getMaxHealth(),
                bot.getHealth() + Math.max(0.0, healAmount)
        ));

        if (regenerationTicks > 0) {
            bot.addPotionEffect(new PotionEffect(
                    PotionEffectType.REGENERATION,
                    regenerationTicks,
                    Math.max(0, regenerationAmplifier)
            ));
        }
    }

    // =====================================================
    // ENDER PEARLS
    // =====================================================

    private void usePearl(
            Zombie bot,
            UUID uuid,
            Player leader
    ) {

        if (!getConfig().getBoolean(
                "bots.enderpearls.enabled",
                true
        )) {
            return;
        }

        int pearls = enderPearls.getOrDefault(uuid, 0);

        if (pearls <= 0) {
            return;
        }

        double distance = bot.getLocation()
                .distance(leader.getLocation());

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
                leader.getLocation()
                        .getDirection()
                        .multiply(-2)
        );

        if (!destination.getBlock().isPassable()) {
            return;
        }

        // Телепортация вместо настоящего броска жемчуга.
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

        message(player, "&c&l══════════════════════════");
        message(player, "&c&l       КРАСНАЯ МАФИЯ");
        message(player, "&c&l══════════════════════════");

        message(player, "&7Лидер: &f"
                + getConfig().getString("settings.leader"));

        message(player, "&7Ботов в системе: &f" + bots.size());

        message(player, "&7Участников: &f"
                + getConfig().getStringList("members.players").size());

        message(player, "&8");

        message(player, "&6&l1. УПРАВЛЕНИЕ БОТАМИ");

        message(player, "&e/chaosmafia bot add <количество>");
        message(player, "&7Создать ботов. Максимум за один вызов: 100.");

        message(player, "&e/chaosmafia bot clear <количество>");
        message(player, "&7Удалить указанное количество ботов.");

        message(player, "&7Если указать 0, будут удалены все боты.");

        message(player, "&8");

        message(player, "&6&l2. ЭКИПИРОВКА БОТОВ");

        message(player, "&e/chaosmafia bot armor add");
        message(player, "&7Скопировать надетую броню.");

        message(player, "&e/chaosmafia bot armor safe");
        message(player, "&7Сохранить скопированную броню.");

        message(player, "&e/chaosmafia bot armor clear");
        message(player, "&7Удалить сохранённую броню.");

        message(player, "&8");

        message(player, "&e/chaosmafia bot sword add");
        message(player, "&7Скопировать предмет в основной руке.");

        message(player, "&e/chaosmafia bot sword safe");
        message(player, "&7Сохранить предмет для ботов.");

        message(player, "&e/chaosmafia bot sword clear");
        message(player, "&7Убрать сохранённый предмет.");

        message(player, "&8");

        message(player, "&e/chaosmafia bot shield add");
        message(player, "&7Скопировать щит из основной руки.");

        message(player, "&e/chaosmafia bot shield safe");
        message(player, "&7Сохранить щит для ботов.");

        message(player, "&e/chaosmafia bot shield clear");
        message(player, "&7Убрать сохранённый щит.");

        message(player, "&8");

        message(player, "&6&l3. УЧАСТНИКИ МАФИИ");

        message(player, "&e/chaosmafia add <ник>");
        message(player, "&7Добавить игрока в состав мафии.");

        message(player, "&e/chaosmafia off <ник>");
        message(player, "&7Исключить игрока из состава.");

        message(player, "&e/chaosmafia list");
        message(player, "&7Посмотреть список участников.");

        message(player, "&8");

        message(player, "&6&l4. НЕВИДИМОСТЬ");

        message(player, "&e/chaosmafia inv on <ник>");
        message(player, "&7Включить невидимость участнику.");

        message(player, "&e/chaosmafia inv off <ник>");
        message(player, "&7Выключить невидимость участнику.");

        message(player, "&8");

        message(player, "&6&l5. СИСТЕМА ЛИДЕРСТВА");

        message(player, "&e/chaosmafia leader <ник>");
        message(player, "&7Назначить нового лидера.");

        message(player, "&7Менять лидера может только agera_orix2.");

        message(player, "&8");

        message(player, "&6&l6. ПОВЕДЕНИЕ БОТОВ");

        message(player, "&7• Боты следуют за лидером по земле.");
        message(player, "&7• Если лидер смотрит на бота, тот стоит.");
        message(player, "&7• Если лидер отводит взгляд и уходит,");
        message(player, "&7  бот возвращается в строй.");
        message(player, "&7• При нападении на лидера включается комбо.");
        message(player, "&7• Если лидер атакует, боты атакуют цель.");
        message(player, "&7• Боты используют яблоки для лечения.");
        message(player, "&7• Боты могут использовать жемчуг.");
        message(player, "&7• После смерти выпадают ресурсы и экипировка.");

        message(player, "&8");

        message(player, "&6&l7. ДОПОЛНИТЕЛЬНО");

        message(player, "&e/chaosmafia info");
        message(player, "&7Открыть эту справку.");

        message(player, "&c&l══════════════════════════");
    }
}