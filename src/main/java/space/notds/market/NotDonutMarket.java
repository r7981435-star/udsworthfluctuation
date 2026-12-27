package space.notds.market;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketContainer;

import java.lang.reflect.InvocationTargetException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class NotDonutMarket extends JavaPlugin implements Listener {
    private final Random random = new Random();
    private final Map<String, Double> basePrices = new LinkedHashMap<>();
    private final Map<String, Double> multipliers = new LinkedHashMap<>();

    private Object udsWorthManager;
    private Object udsWorthConfig;
    private Method worthReload;
    private Object udsPlayerDataManager;
    private Method getPlayerData;
    private Method isWorthDisplayEnabled;
    private Method setWorthDisplayEnabled;
    private Method saveAllPlayerData;
    private Method syncWorthDisplay;
    private File dataFile;
    private YamlConfiguration state;
    private BukkitTask marketUpdateTask;
    private BukkitTask economyEventTask;
    private double economyMultiplier = 1.0;
    private ProtocolManager protocolManager;
    private BukkitTask visibleLoreTask;
    private final Map<UUID, Integer> containerStateIds = new HashMap<>();
    private final Map<UUID, Integer> containerIds = new HashMap<>();
    private final Set<String> excludedTitleKeywords = new HashSet<>(List.of(
            "shop", "sell", "auction", " ah", "ah ", "worth", "market", "price", "confirm sell"));

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        if (!hookIntoUds2()) {
            getLogger().severe("Could not hook into UltimateDonutSmp2's worth API. Disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        dataFile = new File(getDataFolder(), "market-data.yml");
        if (!dataFile.exists()) {
            try {
                getDataFolder().mkdirs();
                dataFile.createNewFile();
            } catch (IOException exception) {
                getLogger().severe("Could not create market-data.yml: " + exception.getMessage());
                Bukkit.getPluginManager().disablePlugin(this);
                return;
            }
        }
        state = YamlConfiguration.loadConfiguration(dataFile);
        economyMultiplier = clamp(
                state.getDouble("economy-multiplier", 1.0),
                getConfig().getDouble("economy-minimum-multiplier", 0.35),
                getConfig().getDouble("economy-maximum-multiplier", 2.50));

        if (!capturePrices()) {
            getLogger().severe("Could not find UDS2 worth.yml PRICES section or any configured prices.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        addEveryVanillaItem();

        saveState();
        applyPrices();
        if (!hookPacketDisplay()) {
            getLogger().severe("Could not enable the ProtocolLib item display hook. Disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        visibleLoreTask = Bukkit.getScheduler().runTaskTimer(this, this::refreshVisibleInventoryLore, 20L, 20L);

        long reapplyTicks = Math.max(1L, getConfig().getLong("reapply-minutes", 1L)) * 1200L;
        Bukkit.getScheduler().runTaskTimer(this, this::applyPrices, reapplyTicks, reapplyTicks);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::enforceWorthDisplayForOnlinePlayers, 20L, 20L);
        Bukkit.getScheduler().runTask(this, this::enforceWorthDisplayForOnlinePlayers);
        scheduleNextMarketUpdate();
        scheduleNextEconomyEvent();

        getLogger().info("Market enabled for " + basePrices.size()
                + " UDS2 worth entries. Global economy multiplier: "
                + String.format(java.util.Locale.US, "%.3fx", economyMultiplier));
    }

    private boolean hookPacketDisplay() {
        Plugin protocolLib = Bukkit.getPluginManager().getPlugin("ProtocolLib");
        if (protocolLib == null || !protocolLib.isEnabled()) return false;
        try {
            protocolManager = ProtocolLibrary.getProtocolManager();
            protocolManager.addPacketListener(new PacketAdapter(
                    this, ListenerPriority.NORMAL,
                    PacketType.Play.Server.WINDOW_ITEMS, PacketType.Play.Server.SET_SLOT) {
                @Override
                public void onPacketSending(PacketEvent event) {
                    Player player = event.getPlayer();
                    if (isExcludedInventory(player)) return;
                    PacketContainer packet = event.getPacket();
                    try {
                        if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
                            if (packet.getIntegers().size() > 1) {
                                containerIds.put(player.getUniqueId(), packet.getIntegers().read(0));
                                containerStateIds.put(player.getUniqueId(), packet.getIntegers().read(1));
                            }
                            var items = packet.getItemListModifier();
                            if (items.size() > 0) {
                                List<ItemStack> source = items.read(0);
                                if (source != null) {
                                    List<ItemStack> changed = new ArrayList<>(source.size());
                                    for (ItemStack item : source) changed.add(withCurrentWorthLore(item));
                                    items.write(0, changed);
                                }
                            }
                        } else {
                            if (packet.getIntegers().size() > 1) {
                                int containerId = packet.getIntegers().read(0);
                                if (containerId >= 0) containerIds.put(player.getUniqueId(), containerId);
                                containerStateIds.put(player.getUniqueId(), packet.getIntegers().read(1));
                            }
                            var modifier = packet.getItemModifier();
                            if (modifier.size() > 0) {
                                ItemStack item = modifier.read(0);
                                modifier.write(0, withCurrentWorthLore(item));
                            }
                        }
                    } catch (RuntimeException exception) {
                        getLogger().fine("Skipped an unsupported inventory packet for " + player.getName()
                                + ": " + exception.getMessage());
                    }
                }
            });
            getLogger().info("ProtocolLib item display hook enabled; market lore is packet-only.");
            return true;
        } catch (Throwable exception) {
            getLogger().severe("Could not register ProtocolLib packet listener: " + exception);
            return false;
        }
    }

    private boolean isExcludedInventory(Player player) {
        if (player == null) return true;
        String title;
        try {
            title = player.getOpenInventory().getTitle().toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return false;
        }
        for (String keyword : excludedTitleKeywords) {
            if (title.contains(keyword)) return true;
        }
        for (String keyword : getConfig().getStringList("lore-excluded-inventory-title-keywords")) {
            if (!keyword.isBlank() && title.contains(keyword.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private ItemStack withCurrentWorthLore(ItemStack original) {
        if (original == null || original.getType().isAir()) return original;
        Double price = currentPrice(original.getType());
        if (price == null || !Double.isFinite(price) || price <= 0.0) return original;

        ItemStack display = original.clone();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) return display;
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.removeIf(line -> {
            String withoutHex = line.replaceAll("(?i)§x(§[0-9a-f]){6}", "");
            String plain = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', withoutHex));
            return plain != null && plain.trim().matches("~?\\$\\s*[0-9][0-9,]*(\\.[0-9]+)?");
        });

        DecimalFormat format = new DecimalFormat("#,##0.##",
                DecimalFormatSymbols.getInstance(Locale.US));
        String worthLine = ChatColor.DARK_GRAY + "~" + "§x§0§0§F§C§0§0$ "
                + ChatColor.WHITE + format.format(price);
        lore.add(worthLine);
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    private Double currentPrice(Material material) {
        String suffix = "." + material.name();
        for (Map.Entry<String, Double> entry : basePrices.entrySet()) {
            if (entry.getKey().toUpperCase(Locale.ROOT).endsWith(suffix)) {
                return entry.getValue() * multipliers.getOrDefault(entry.getKey(), 1.0) * economyMultiplier;
            }
        }
        return null;
    }

    /**
     * Re-sends only item slots that have a market price. The server inventory and its item NBT
     * are never changed; this only updates the client-side view so an already-open tooltip can
     * pick up a newly changed price without closing/reopening the GUI.
     */
    private void refreshVisibleInventoryLore() {
        if (protocolManager == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isExcludedInventory(player)) continue;
            InventoryView view = player.getOpenInventory();
            int windowId = containerIds.getOrDefault(player.getUniqueId(), 0);
            int stateId = containerStateIds.getOrDefault(player.getUniqueId(), 0);
            for (int slot = 0; slot < view.countSlots(); slot++) {
                ItemStack actual = view.getItem(slot);
                ItemStack display = withCurrentWorthLore(actual);
                if (display == actual || display == null || display.getType().isAir()) continue;
                try {
                    PacketContainer update = protocolManager.createPacket(PacketType.Play.Server.SET_SLOT);
                    update.getModifier().writeDefaults();
                    var integers = update.getIntegers();
                    if (integers.size() >= 3) {
                        integers.write(0, windowId);
                        integers.write(1, stateId);
                        integers.write(2, slot);
                    } else if (integers.size() >= 2) {
                        integers.write(0, windowId);
                        integers.write(1, slot);
                    } else {
                        continue;
                    }
                    update.getItemModifier().write(0, display);
                    protocolManager.sendServerPacket(player, update, false);
                } catch (RuntimeException exception) {
                    getLogger().fine("Could not update visible slot " + slot + " for "
                            + player.getName() + ": " + exception.getMessage());
                }
            }
        }
    }

    private boolean hookIntoUds2() {
        Plugin uds = Bukkit.getPluginManager().getPlugin("UltimateDonutSmp2");
        if (uds == null || !uds.isEnabled()) return false;
        try {
            Object configManager = uds.getClass().getMethod("getConfigManager").invoke(uds);
            Object udsConfig = configManager.getClass().getMethod("getConfig").invoke(configManager);
            Method configSet = udsConfig.getClass().getMethod("set", String.class, Object.class);
            configSet.invoke(udsConfig, "PRICE-TAG.ENABLED", true);
            configSet.invoke(udsConfig, "PRICE-TAG.FORMAT", "&8~&#00FC00$ &f%price%");

            udsWorthConfig = configManager.getClass().getMethod("getWorth").invoke(configManager);
            udsWorthManager = uds.getClass().getMethod("getWorthManager").invoke(uds);
            worthReload = udsWorthManager.getClass().getMethod("reload");
            syncWorthDisplay = udsWorthManager.getClass().getMethod("syncWorthDisplay", Player.class, boolean.class);

            udsPlayerDataManager = uds.getClass().getMethod("getPlayerDataManager").invoke(uds);
            getPlayerData = udsPlayerDataManager.getClass().getMethod("get", Player.class);
            Class<?> playerDataClass = Class.forName(
                    "com.bx.ultimateDonutSmp2.models.PlayerData", true, uds.getClass().getClassLoader());
            isWorthDisplayEnabled = playerDataClass.getMethod("isWorthDisplayEnabled");
            setWorthDisplayEnabled = playerDataClass.getMethod("setWorthDisplayEnabled", boolean.class);
            saveAllPlayerData = udsPlayerDataManager.getClass().getMethod("saveAll");

            getLogger().info("UDS2 worth lore overridden: &8~&#00FC00$ &f%price% (always enabled).");
            return udsWorthConfig != null && udsWorthManager != null;
        } catch (ReflectiveOperationException exception) {
            getLogger().severe("UDS2 API hook failed: " + exception);
            return false;
        }
    }

    private boolean capturePrices() {
        try {
            Method getSection = udsWorthConfig.getClass().getMethod("getConfigurationSection", String.class);
            ConfigurationSection prices = (ConfigurationSection) getSection.invoke(udsWorthConfig, "PRICES");
            if (prices == null) return false;
            collectPriceLeaves(prices, "PRICES");
            return !basePrices.isEmpty();
        } catch (ReflectiveOperationException exception) {
            getLogger().severe("Could not read UDS2 PRICES section: " + exception);
            return false;
        }
    }

    private void collectPriceLeaves(ConfigurationSection section, String path) {
        for (String key : section.getKeys(false)) {
            String childPath = path + "." + key;
            Object value = section.get(key);
            if (value instanceof ConfigurationSection child) {
                collectPriceLeaves(child, childPath);
            } else if (value instanceof Number number) {
                double base = number.doubleValue();
                if (!Double.isFinite(base) || base <= 0.0) continue;
                basePrices.put(childPath, base);
                double savedBase = state.getDouble("base." + childPath, Double.NaN);
                if (!Double.isFinite(savedBase) || savedBase <= 0.0) {
                    state.set("base." + childPath, base);
                } else {
                    basePrices.put(childPath, savedBase);
                }
                double multiplier = state.getDouble("multipliers." + childPath, 1.0);
                multipliers.put(childPath, clamp(multiplier,
                        getConfig().getDouble("item-minimum-multiplier", 0.75),
                        getConfig().getDouble("item-maximum-multiplier", 1.50)));
            }
        }
    }

    /** Adds every item Material known by the running Paper server. Existing UDS2 worth entries win. */
    private void addEveryVanillaItem() {
        int added = 0;
        for (Material material : Material.values()) {
            if (!material.isItem() || material.isAir()) continue;

            String materialName = material.name();
            boolean alreadyConfigured = basePrices.keySet().stream()
                    .anyMatch(path -> path.equalsIgnoreCase("PRICES." + materialName)
                            || path.toUpperCase(java.util.Locale.ROOT).endsWith("." + materialName));
            if (alreadyConfigured) continue;

            String path = "PRICES." + materialName;
            double generatedBase = estimateBasePrice(material);
            double savedBase = state.getDouble("base." + path, Double.NaN);
            if (Double.isFinite(savedBase) && savedBase > 0.0) generatedBase = savedBase;

            basePrices.put(path, generatedBase);
            double multiplier = state.getDouble("multipliers." + path, 1.0);
            multipliers.put(path, clamp(multiplier,
                    getConfig().getDouble("item-minimum-multiplier", 0.75),
                    getConfig().getDouble("item-maximum-multiplier", 1.50)));
            added++;
        }
        getLogger().info("Added " + added + " automatically priced Minecraft items; total market entries: "
                + basePrices.size() + ".");
    }

    private double estimateBasePrice(Material material) {
        String name = material.name();
        if (name.equals("DRAGON_EGG")) return 5000.0;
        if (name.equals("ELYTRA")) return 2500.0;
        if (name.equals("NETHER_STAR")) return 1200.0;
        if (name.contains("NETHERITE")) return 500.0;
        if (name.equals("TOTEM_OF_UNDYING")) return 600.0;
        if (name.equals("TRIDENT")) return 450.0;
        if (name.equals("ENCHANTED_GOLDEN_APPLE")) return 1000.0;
        if (name.equals("BEACON")) return 350.0;
        if (name.contains("ANCIENT_DEBRIS")) return 250.0;
        if (name.contains("DIAMOND")) return 120.0;
        if (name.contains("EMERALD")) return 70.0;
        if (name.contains("SHULKER")) return 100.0;
        if (name.contains("HEART_OF_THE_SEA")) return 200.0;
        if (name.contains("GOLDEN_APPLE")) return 45.0;
        if (name.contains("RAW_") || name.endsWith("_ORE")) return 18.0;
        if (name.endsWith("_SPAWN_EGG")) return 35.0;
        if (name.startsWith("MUSIC_DISC_")) return 60.0;
        if (name.contains("POTION") || name.equals("EXPERIENCE_BOTTLE")) return 12.0;
        if (name.contains("INGOT")) return name.contains("GOLD") ? 25.0 : 15.0;
        if (name.contains("COAL") || name.equals("CHARCOAL")) return 4.0;
        if (name.contains("LOG") || name.contains("WOOD") || name.contains("STEM")
                || name.contains("HYPHAE")) return 3.0;
        if (material.isEdible()) return 3.0;

        short durability = material.getMaxDurability();
        if (durability > 0) {
            if (name.startsWith("NETHERITE_")) return 500.0;
            if (name.startsWith("DIAMOND_")) return 180.0;
            if (name.startsWith("IRON_")) return 45.0;
            if (name.startsWith("GOLDEN_")) return 30.0;
            if (name.startsWith("STONE_")) return 18.0;
            if (name.startsWith("WOODEN_")) return 8.0;
            return Math.max(8.0, Math.min(100.0, durability / 10.0));
        }

        if (material.isBlock()) return 1.0;
        return 2.0;
    }

    private void applyPrices() {
        if (udsWorthConfig == null || udsWorthManager == null) return;
        try {
            Method set = udsWorthConfig.getClass().getMethod("set", String.class, Object.class);
            for (Map.Entry<String, Double> entry : basePrices.entrySet()) {
                double itemMultiplier = multipliers.getOrDefault(entry.getKey(), 1.0);
                double adjusted = entry.getValue() * itemMultiplier * economyMultiplier;
                set.invoke(udsWorthConfig, entry.getKey(), adjusted);
            }
            // Reload worth calculations only. Do not resync inventories: existing item lore
            // stays visually unchanged until that item is naturally sent/updated again.
            worthReload.invoke(udsWorthManager);
        } catch (ReflectiveOperationException exception) {
            getLogger().severe("Could not apply live UDS2 prices: " + exception);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        containerIds.put(event.getPlayer().getUniqueId(), 0);
        containerStateIds.put(event.getPlayer().getUniqueId(), 0);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(this, () -> enforceWorthDisplay(event.getPlayer()), 2L);
    }

    private void enforceWorthDisplayForOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) enforceWorthDisplay(player);
    }

    private void enforceWorthDisplay(Player player) {
        if (player == null || !player.isOnline() || udsPlayerDataManager == null) return;
        try {
            Object data = getPlayerData.invoke(udsPlayerDataManager, player);
            if (data == null) return;
            boolean enabled = (Boolean) isWorthDisplayEnabled.invoke(data);
            if (!enabled) {
                setWorthDisplayEnabled.invoke(data, true);
                // A one-time sync is needed only when a player disables the setting or joins.
                // Market price updates never trigger inventory resyncs.
                syncWorthDisplay.invoke(udsWorthManager, player, true);
                saveAllPlayerData.invoke(udsPlayerDataManager);
            }
        } catch (ReflectiveOperationException exception) {
            getLogger().warning("Could not enforce UDS2 worth display for " + player.getName() + ": " + exception.getMessage());
        }
    }

    private void scheduleNextMarketUpdate() {
        if (marketUpdateTask != null) marketUpdateTask.cancel();

        int min = Math.max(1, getConfig().getInt("update-min-seconds", 15));
        int max = Math.max(min, getConfig().getInt("update-max-seconds", 120));
        int preferredMin = Math.max(min, getConfig().getInt("preferred-min-seconds", 30));
        int preferredMax = Math.min(max, Math.max(preferredMin, getConfig().getInt("preferred-max-seconds", 60)));
        double preferredChance = clamp(getConfig().getDouble("preferred-chance", 0.70), 0.0, 1.0);

        int seconds;
        double roll = random.nextDouble();
        if (roll < preferredChance) {
            seconds = random.nextInt(preferredMax - preferredMin + 1) + preferredMin;
        } else if (roll < preferredChance + (1.0 - preferredChance) / 2.0) {
            int shortMax = Math.min(max, preferredMin);
            seconds = random.nextInt(Math.max(1, shortMax - min + 1)) + min;
        } else {
            int longMin = Math.min(max, preferredMax);
            seconds = random.nextInt(Math.max(1, max - longMin + 1)) + longMin;
        }

        marketUpdateTask = Bukkit.getScheduler().runTaskLater(this, () -> {
            advanceMarket();
            scheduleNextMarketUpdate();
        }, seconds * 20L);
    }

    private void advanceMarket() {
        double min = getConfig().getDouble("item-minimum-multiplier", 0.60);
        double max = getConfig().getDouble("item-maximum-multiplier", 1.75);
        double drift = getConfig().getDouble("item-upward-drift", 0.005);
        double down = getConfig().getDouble("item-random-down", 0.045);
        double up = getConfig().getDouble("item-random-up", 0.065);
        double crashChance = getConfig().getDouble("item-crash-chance", 0.035);
        double crashMin = getConfig().getDouble("item-crash-min", 0.08);
        double crashMax = getConfig().getDouble("item-crash-max", 0.16);
        double minimumPriceChange = Math.max(0.0, getConfig().getDouble("minimum-price-change", 0.10));

        for (String path : multipliers.keySet()) {
            double change = (random.nextDouble() * (down + up)) - down + drift;
            if (random.nextDouble() < crashChance) {
                change -= crashMin + random.nextDouble() * Math.max(0.0, crashMax - crashMin);
            }
            double current = multipliers.get(path);
            double currentPrice = basePrices.getOrDefault(path, 0.0) * current * economyMultiplier;
            if (minimumPriceChange > 0.0 && currentPrice > 0.0
                    && Math.abs(currentPrice * change) < minimumPriceChange) {
                double direction = change < 0.0 ? -1.0 : 1.0;
                change = direction * minimumPriceChange / currentPrice;
            }
            multipliers.put(path, clamp(current * (1.0 + change), min, max));
        }

        saveState();
        applyPrices();
        getLogger().info("Individual market prices updated (" + multipliers.size() + " items).");
    }

    private void scheduleNextEconomyEvent() {
        if (economyEventTask != null) economyEventTask.cancel();

        int minMinutes = Math.max(1, getConfig().getInt("economy-event-min-minutes", 8));
        int maxMinutes = Math.max(minMinutes, getConfig().getInt("economy-event-max-minutes", 20));
        int minutes = random.nextInt(maxMinutes - minMinutes + 1) + minMinutes;

        economyEventTask = Bukkit.getScheduler().runTaskLater(this, () -> {
            triggerEconomyEvent();
            scheduleNextEconomyEvent();
        }, minutes * 1200L);
    }

    /** Occasionally shifts every item's effective base value in the same direction. */
    private void triggerEconomyEvent() {
        double chance = clamp(getConfig().getDouble("economy-event-chance", 0.70), 0.0, 1.0);
        if (random.nextDouble() > chance) {
            getLogger().info("No economy-wide event this cycle.");
            return;
        }

        boolean increase = random.nextBoolean();
        double low = getConfig().getDouble(
                increase ? "economy-increase-min" : "economy-drop-min",
                increase ? 1.20 : 0.55);
        double high = getConfig().getDouble(
                increase ? "economy-increase-max" : "economy-drop-max",
                increase ? 1.55 : 0.80);
        if (high < low) {
            double swap = low;
            low = high;
            high = swap;
        }

        double factor = low + random.nextDouble() * (high - low);
        double previous = economyMultiplier;
        economyMultiplier = clamp(
                economyMultiplier * factor,
                getConfig().getDouble("economy-minimum-multiplier", 0.35),
                getConfig().getDouble("economy-maximum-multiplier", 2.50));

        saveState();
        applyPrices();

        double percent = (factor - 1.0) * 100.0;
        getLogger().info(String.format(java.util.Locale.US,
                "ECONOMY-WIDE %s: factor %.2fx (%+.1f%%); global level %.3fx -> %.3fx.",
                increase ? "BOOM" : "DROP", factor, percent, previous, economyMultiplier));
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private void saveState() {
        if (state == null) return;
        state.set("economy-multiplier", economyMultiplier);
        for (Map.Entry<String, Double> entry : basePrices.entrySet()) {
            state.set("base." + entry.getKey(), entry.getValue());
            state.set("multipliers." + entry.getKey(), multipliers.getOrDefault(entry.getKey(), 1.0));
        }
        try {
            state.save(dataFile);
        } catch (IOException exception) {
            getLogger().severe("Could not save market-data.yml: " + exception.getMessage());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("market")) return false;
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("notdonutmarket.admin")) {
                sender.sendMessage(ChatColor.RED + "You don't have permission.");
                return true;
            }
            reloadConfig();
            economyMultiplier = clamp(economyMultiplier,
                    getConfig().getDouble("economy-minimum-multiplier", 0.35),
                    getConfig().getDouble("economy-maximum-multiplier", 2.50));
            applyPrices();
            scheduleNextMarketUpdate();
            scheduleNextEconomyEvent();
            saveState();
            sender.sendMessage(ChatColor.GREEN + "Market configuration reloaded and live prices reapplied.");
            return true;
        }

        sender.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "NOT DONUT SMP MARKET");
        sender.sendMessage(ChatColor.YELLOW + String.format(java.util.Locale.US,
                "Whole economy: %.3fx (%+.1f%%)",
                economyMultiplier, (economyMultiplier - 1.0) * 100.0));
        sender.sendMessage(ChatColor.GRAY + "Item prices update every 15-120 seconds (usually 30-60).");
        sender.sendMessage(ChatColor.GRAY + "Economy-wide booms/drops can affect every item at once.");

        List<Map.Entry<String, Double>> movers = new ArrayList<>(multipliers.entrySet());
        movers.sort(Comparator.comparingDouble(entry -> Math.abs(entry.getValue() - 1.0)));
        int shown = 0;
        for (int i = movers.size() - 1; i >= 0 && shown < 6; i--) {
            Map.Entry<String, Double> entry = movers.get(i);
            double percent = (entry.getValue() * economyMultiplier - 1.0) * 100.0;
            ChatColor color = percent >= 0 ? ChatColor.GREEN : ChatColor.RED;
            sender.sendMessage(ChatColor.GRAY + entry.getKey().replace("PRICES.", "") + ": "
                    + color + String.format(java.util.Locale.US, "%+.1f%%", percent));
            shown++;
        }
        sender.sendMessage(ChatColor.DARK_GRAY + "Admin: /market reload");
        return true;
    }

    @Override
    public void onDisable() {
        if (marketUpdateTask != null) marketUpdateTask.cancel();
        if (economyEventTask != null) economyEventTask.cancel();
        if (visibleLoreTask != null) visibleLoreTask.cancel();
        if (protocolManager != null) protocolManager.removePacketListeners(this);
        saveState();
    }
}
