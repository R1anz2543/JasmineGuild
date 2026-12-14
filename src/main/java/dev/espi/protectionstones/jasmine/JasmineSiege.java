package dev.espi.protectionstones.jasmine;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * ตัวรวมโมดูล Jasmine Siege + Guild ที่ฝังอยู่ใน ProtectionStones
 * (ถูกเรียกจาก ProtectionStones.onEnable / onDisable)
 */
public class JasmineSiege {
    private final JavaPlugin ps;
    private YamlConfiguration config;

    public DataStore data;
    public TerritoryManager territories;
    public WarManager wars;
    public GuildManager guilds;
    public GuildGui guildGui;
    public WarGui warGui;
    public VaultManager vaults;
    public GuildEconomy guildEco;
    public VaultGui vaultGui;
    public BankGui bankGui;
    public NamespacedKey raidKey;
    private Economy economy;

    public JasmineSiege(JavaPlugin ps) {
        this.ps = ps;
    }

    // ---------- plugin-like helpers ----------
    public JavaPlugin plugin() { return ps; }
    public File getDataFolder() { return ps.getDataFolder(); }
    public Logger getLogger() { return ps.getLogger(); }
    public FileConfiguration getConfig() { return config; }
    public void reloadConfig() { loadConfig(); }

    /** ย้ายไฟล์จากชื่อเดิม (castlesiege-*.yml) มาเป็นชื่อใหม่ ถ้าเคยใช้เวอร์ชันก่อนหน้า (ไม่ลบไฟล์เก่า) */
    private void migrateLegacyFiles() {
        String[][] pairs = {
                {"castlesiege.yml", "jasminesiege.yml"},
                {"castlesiege-data.yml", "jasminesiege-data.yml"},
                {"castlesiege-guilds.yml", "jasminesiege-guilds.yml"}
        };
        for (String[] pr : pairs) {
            File oldF = new File(ps.getDataFolder(), pr[0]);
            File newF = new File(ps.getDataFolder(), pr[1]);
            if (oldF.exists() && !newF.exists()) {
                try {
                    java.nio.file.Files.copy(oldF.toPath(), newF.toPath());
                    getLogger().info("ย้ายไฟล์ " + pr[0] + " -> " + pr[1]);
                } catch (java.io.IOException e) {
                    getLogger().warning("ย้ายไฟล์ " + pr[0] + " ไม่สำเร็จ: " + e.getMessage());
                }
            }
        }
    }

    private void loadConfig() {
        File f = new File(ps.getDataFolder(), "jasminesiege.yml");
        if (!f.exists()) ps.saveResource("jasminesiege.yml", false);
        config = YamlConfiguration.loadConfiguration(f);
        InputStream in = ps.getResource("jasminesiege.yml");
        if (in != null) {
            // key ใหม่ที่ไม่มีในไฟล์เดิมจะใช้ค่าเริ่มต้นจาก jar
            config.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
        }
    }

    // ---------- lifecycle ----------
    public void enable() {
        migrateLegacyFiles();
        loadConfig();
        raidKey = new NamespacedKey(ps, "raid_flag");

        data = new DataStore(this);
        data.load();
        vaults = new VaultManager(this);
        guilds = new GuildManager(this);
        guilds.load();
        guildGui = new GuildGui(this);
        warGui = new WarGui(this);
        guildEco = new GuildEconomy(this);
        vaultGui = new VaultGui(this);
        bankGui = new BankGui(this);
        territories = new TerritoryManager(this);
        wars = new WarManager(this);

        Bukkit.getPluginManager().registerEvents(new TerritoryListener(this), ps);
        Bukkit.getPluginManager().registerEvents(new WarListener(this), ps);
        Bukkit.getPluginManager().registerEvents(new GuildListener(this), ps);

        bind("siege", new SiegeCommand(this));
        bind("guild", new GuildCommand(this));

        Bukkit.getScheduler().runTask(ps, () -> guilds.syncAll());
        wars.start();
        getLogger().info("โมดูล Jasmine Siege (ธงอาณาเขต + สงคราม + กิลด์) เริ่มทำงานแล้ว");
    }

    public void disable() {
        if (wars != null) wars.shutdown();
        if (data != null) data.save();
        if (guilds != null) guilds.save();
    }

    private void bind(String name, CommandExecutor ex) {
        PluginCommand pc = ps.getCommand(name);
        if (pc == null) {
            getLogger().warning("ไม่พบคำสั่ง /" + name + " ใน plugin.yml");
            return;
        }
        pc.setExecutor(ex);
        if (ex instanceof TabCompleter tc) pc.setTabCompleter(tc);
    }

    // ---------- economy ----------
    public Economy economy() {
        if (economy == null && Bukkit.getPluginManager().getPlugin("Vault") != null) {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) economy = rsp.getProvider();
        }
        return economy;
    }

    public boolean charge(OfflinePlayer p, double amount) {
        if (amount <= 0) return true;
        Economy e = economy();
        if (e == null || !e.has(p, amount)) return false;
        return e.withdrawPlayer(p, amount).transactionSuccess();
    }

    public void pay(OfflinePlayer p, double amount) {
        Economy e = economy();
        if (e != null && amount > 0) e.depositPlayer(p, amount);
    }

    // ---------- messages ----------
    public String msg(String key, Object... kv) {
        String s = getConfig().getString("messages." + key);
        if (s == null) s = key;
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
        }
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    public void send(CommandSender to, String key, Object... kv) {
        if (to == null) return;
        to.sendMessage(msg("prefix") + msg(key, kv));
    }

    public String name(UUID u) {
        String n = Bukkit.getOfflinePlayer(u).getName();
        return n == null ? "?" : n;
    }

    public static String fmt(long ms) {
        if (ms < 60_000) return Math.max(0, ms / 1000) + " วินาที";
        long m = ms / 60_000;
        long h = m / 60;
        m %= 60;
        return h > 0 ? h + " ชม. " + m + " นาที" : m + " นาที";
    }

    // ---------- raid flag item ----------
    /** ซื้อธง Raid (ใช้ร่วมกันระหว่างคำสั่งและ GUI) @return null = สำเร็จ */
    public String buyRaid(Player p) {
        double price = getConfig().getDouble("raid-flag.price", 0);
        if (price <= 0) return "no-perm";
        if (economy() == null) return "err-eco";
        if (!charge(p, price)) return "err-no-money";
        giveRaid(p);
        send(p, "raid-bought", "price", price);
        return null;
    }

    public void giveRaid(Player p) {
        for (ItemStack left : p.getInventory().addItem(createRaidFlag()).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
    }

    public ItemStack createRaidFlag() {
        Material mat = Material.RED_BANNER;
        try {
            mat = Material.valueOf(getConfig().getString("raid-flag.material", "RED_BANNER").toUpperCase());
        } catch (IllegalArgumentException ignored) { }
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setDisplayName(ChatColor.translateAlternateColorCodes('&', getConfig().getString("raid-flag.name", "&c&lธง Raid")));
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "คลิกขวาในเขตศัตรูเพื่อประกาศสงคราม");
            m.setLore(lore);
            m.getPersistentDataContainer().set(raidKey, PersistentDataType.BYTE, (byte) 1);
            it.setItemMeta(m);
        }
        return it;
    }

    public boolean isRaidFlag(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return false;
        ItemMeta m = it.getItemMeta();
        return m != null && m.getPersistentDataContainer().has(raidKey, PersistentDataType.BYTE);
    }
}
