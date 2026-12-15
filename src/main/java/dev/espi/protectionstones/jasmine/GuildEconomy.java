package dev.espi.protectionstones.jasmine;

import dev.espi.protectionstones.PSProtectBlock;
import dev.espi.protectionstones.ProtectionStones;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** เงินกองกลางกิลด์: บริจาค, กิลด์ทรี, ร้านค้ากิลด์ */
public class GuildEconomy {
    public static class ShopItem {
        public String id, name, type = "MATERIAL";
        public Material icon = Material.CHEST, material;
        public int amount = 1;
        public double price, serverPrice;
    }

    public static class TreeNode {
        public String id, name, desc;
        public Material icon = Material.CHEST;
        public List<Double> costs = new ArrayList<>();
        public int perLevel;
    }

    private final JasmineSiege pl;

    public GuildEconomy(JasmineSiege pl) {
        this.pl = pl;
    }

    public static String money(double d) {
        if (Math.abs(d - Math.rint(d)) < 0.005) return String.format(Locale.ROOT, "%,d", (long) Math.rint(d));
        return String.format(Locale.ROOT, "%,.2f", d);
    }

    private static String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private VaultLogEntry entry(Player p, VaultLogEntry.Type t) {
        VaultLogEntry e = new VaultLogEntry();
        e.time = System.currentTimeMillis();
        e.player = p.getUniqueId();
        e.playerName = p.getName();
        e.type = t;
        return e;
    }

    private void tellGuild(Guild g, String key, Object... kv) {
        for (UUID u : g.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) pl.send(p, key, kv);
        }
    }

    // ================= บริจาค =================
    /** @return null = สำเร็จ หรือ key ข้อความ error */
    public String donate(Player p, double amount) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0) return "bank-err-number";
        amount = Math.round(amount * 100.0) / 100.0;
        double min = pl.getConfig().getDouble("guild.bank.min-donate", 100);
        if (amount < min) return "bank-err-min";
        if (pl.economy() == null) return "err-eco";
        if (!pl.charge(p, amount)) return "err-no-money";

        g.bank += amount;
        g.donated.merge(p.getUniqueId(), amount, Double::sum);
        pl.guilds.save();

        VaultLogEntry e = entry(p, VaultLogEntry.Type.DONATE);
        e.money = amount;
        pl.vaults.record(g.id, e);

        tellGuild(g, "bank-donated", "player", p.getName(), "amount", money(amount), "balance", money(g.bank));
        return null;
    }

    // ================= กิลด์ทรี =================
    public List<TreeNode> treeNodes() {
        List<TreeNode> out = new ArrayList<>();
        ConfigurationSection s = pl.getConfig().getConfigurationSection("guild.tree.nodes");
        if (s == null) return out;
        for (String id : s.getKeys(false)) {
            if (!(id.equals("vault") || id.equals("members") || id.equals("shield"))) continue; // โหนดที่ระบบรองรับ
            ConfigurationSection c = s.getConfigurationSection(id);
            if (c == null) continue;
            TreeNode n = new TreeNode();
            n.id = id;
            n.name = color(c.getString("name", id));
            n.desc = color(c.getString("desc", ""));
            Material m = Material.matchMaterial(c.getString("icon", ""));
            if (m != null) n.icon = m;
            n.costs = new ArrayList<>(c.getDoubleList("costs"));
            n.perLevel = c.getInt("per-level", 0);
            out.add(n);
        }
        return out;
    }

    public String upgrade(Player p, String nodeId) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (!pl.guilds.hasRole(g, p.getUniqueId(), "guild.tree.upgrade-min-role", Guild.Role.LEADER)) return "tree-err-rank";
        TreeNode node = null;
        for (TreeNode n : treeNodes()) if (n.id.equals(nodeId)) node = n;
        if (node == null) return "g-err-not-found";
        int lvl = g.treeLevel(nodeId);
        if (lvl >= node.costs.size()) return "tree-err-max";
        double cost = node.costs.get(lvl);
        if (g.bank < cost) return "tree-err-bank";

        g.bank -= cost;
        g.tree.put(nodeId, lvl + 1);
        pl.guilds.save();

        VaultLogEntry e = entry(p, VaultLogEntry.Type.UPGRADE);
        e.itemName = ChatColor.stripColor(node.name);
        e.amount = lvl + 1;
        e.money = cost;
        pl.vaults.record(g.id, e);

        tellGuild(g, "tree-upgraded", "player", p.getName(), "node", ChatColor.stripColor(node.name), "level", lvl + 1);
        pl.vaultGui.refreshViewers(g.id);
        return null;
    }

    /** เวลาโล่ป้องกันสงครามที่เพิ่มให้กิลด์ที่ถูกโจมตี (ชั่วโมง) */
    public long shieldBonus(Guild g) {
        if (g == null) return 0;
        int per = pl.getConfig().getInt("guild.tree.nodes.shield.per-level", 12);
        return (long) g.treeLevel("shield") * per;
    }

    // ================= ร้านค้ากิลด์ =================
    public List<ShopItem> shopItems() {
        List<ShopItem> out = new ArrayList<>();
        ConfigurationSection s = pl.getConfig().getConfigurationSection("guild.shop.items");
        if (s == null) return out;
        for (String id : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(id);
            if (c == null) continue;
            ShopItem it = new ShopItem();
            it.id = id;
            it.name = color(c.getString("name", id));
            it.type = c.getString("type", "MATERIAL").toUpperCase();
            it.amount = Math.max(1, c.getInt("amount", 1));
            it.price = c.getDouble("price", 0);
            it.serverPrice = c.getDouble("server-price", 0);
            Material mat = Material.matchMaterial(c.getString("material", ""));
            it.material = mat;
            Material icon = Material.matchMaterial(c.getString("icon", ""));
            it.icon = icon != null ? icon : (mat != null ? mat : Material.CHEST);
            if (it.type.equals("MATERIAL") && mat == null) continue; // ตั้งค่าผิด ข้ามไป
            out.add(it);
        }
        return out;
    }

    /** ราคาต่อ 1 ชุด: ใช้ price ตรง ๆ ถ้าตั้งไว้ ไม่งั้น = ราคาร้านค้าเซิร์ฟเวอร์ × ตัวคูณ (ค่าเริ่มต้น 3) */
    public double price(ShopItem it) {
        if (it.price > 0) return it.price;
        double mult = pl.getConfig().getDouble("guild.shop.multiplier", 3.0);
        return Math.round(it.serverPrice * mult);
    }

    private ItemStack makeItem(ShopItem it) {
        if (it.type.equals("RAID_FLAG")) {
            ItemStack s = pl.createRaidFlag();
            s.setAmount(it.amount);
            return s;
        }
        if (it.type.equals("TERRITORY_FLAG")) {
            PSProtectBlock b = ProtectionStones.getProtectBlockFromAlias(
                    pl.getConfig().getString("territory-block-alias", "jasmine_flag"));
            if (b == null) return null;
            ItemStack s = b.createItem();
            s.setAmount(it.amount);
            return s;
        }
        return new ItemStack(it.material, it.amount);
    }

    /** ซื้อของด้วยเงินกองกลาง — ของเข้า "คลังกิลด์" @return null = สำเร็จ */
    public String buy(Player p, ShopItem it, int qty) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (!pl.guilds.hasRole(g, p.getUniqueId(), "guild.shop.min-role", Guild.Role.OFFICER)) return "shop-err-rank";
        double unit = price(it);
        if (unit <= 0 || qty < 1) return "shop-err-unavailable";
        double total = unit * qty;
        if (g.bank < total) return "shop-err-bank";

        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < qty; i++) {
            ItemStack s = makeItem(it);
            if (s == null) return "shop-err-unavailable";
            stacks.add(s);
        }
        GuildVault v = pl.vaults.get(g.id);
        int cap = pl.vaults.capacity(g);
        if (!v.canFitAll(stacks, cap)) return "shop-err-vault-full";
        for (ItemStack s : stacks) v.deposit(s, cap);
        g.bank -= total;
        pl.guilds.save();

        VaultLogEntry e = entry(p, VaultLogEntry.Type.SHOP);
        ItemStack first = stacks.get(0);
        e.material = first.getType().name();
        e.itemName = ChatColor.stripColor(it.name);
        e.amount = it.amount * qty;
        e.money = total;
        pl.vaults.record(g.id, e); // บันทึกคลัง + ประวัติพร้อมกัน

        pl.vaultGui.refreshViewers(g.id);
        pl.send(p, "shop-bought", "item", it.name, "qty", qty, "price", money(total));
        return null;
    }

    public static String itemLabel(ItemStack it) {
        ItemMeta m = it.getItemMeta();
        if (m != null && m.hasDisplayName()) return ChatColor.stripColor(m.getDisplayName());
        return "";
    }
}
