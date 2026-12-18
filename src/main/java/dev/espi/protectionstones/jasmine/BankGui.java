package dev.espi.protectionstones.jasmine;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** เมนูธนาคารกิลด์ (บริจาค) / กิลด์ทรี / ร้านค้ากิลด์ */
public class BankGui {
    private final JasmineSiege pl;
    /** จำนวนชุดต่อการคลิกซื้อของแต่ละคน (1 / 5 / 10) — ไม่ต้องใช้ Shift+คลิก รองรับมือถือ/Bedrock */
    private final Map<UUID, Integer> shopQty = new HashMap<>();

    public BankGui(JasmineSiege pl) {
        this.pl = pl;
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private void err(Player p, String key) {
        if (key != null) pl.send(p, key);
    }

    private void show(Player p, Menu m) {
        m.fill(Items.glass());
        p.openInventory(m.getInventory());
    }

    private void nav(Menu m, int size, Player p, Runnable back) {
        int row = size - 9;
        ItemStack close = Items.make(Material.BARRIER, c("&c&l✖ ออกจากเมนู"), c("&7ปิดหน้าต่างนี้"));
        if (back != null) {
            m.set(row + 3, Items.make(Material.ARROW, c("&e&l« ย้อนกลับ"), c("&7กลับไปหน้าก่อนหน้า")), e -> back.run());
            m.set(row + 5, close, e -> p.closeInventory());
        } else {
            m.set(row + 4, close, e -> p.closeInventory());
        }
    }

    // ================= ธนาคาร / บริจาค =================
    public void openBank(Player p, Runnable back) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) {
            pl.send(p, "g-err-no-guild");
            return;
        }
        Menu m = new Menu(c("&8ธนาคารกิลด์"), 36);

        List<Map.Entry<UUID, Double>> top = new ArrayList<>(g.donated.entrySet());
        top.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> lore = new ArrayList<>();
        lore.add(c("&7ยอดเงินกองกลาง: &6" + GuildEconomy.money(g.bank)));
        lore.add(c("&7คุณบริจาคแล้ว: &e" + GuildEconomy.money(g.donated.getOrDefault(p.getUniqueId(), 0.0))));
        lore.add(c("&7บริจาคขั้นต่ำ: &f" + GuildEconomy.money(pl.getConfig().getDouble("guild.bank.min-donate", 100))));
        lore.add(c("&8──────────────"));
        lore.add(c("&7ผู้บริจาคสูงสุด"));
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            lore.add(c("&f" + (i + 1) + ". " + pl.name(top.get(i).getKey()) + " &6" + GuildEconomy.money(top.get(i).getValue())));
        }
        if (top.isEmpty()) lore.add(c("&8ยังไม่มีใครบริจาค"));
        lore.add(c("&8──────────────"));
        lore.add(c("&7ใช้เงินนี้ซื้อของจากร้านค้ากิลด์และอัปเกรดกิลด์ทรี"));
        m.set(4, Items.make(Material.GOLD_BLOCK, c("&6&lเงินกองกลางกิลด์"), lore), null);

        List<Double> presets = pl.getConfig().getDoubleList("guild.bank.donate-presets");
        for (int i = 0; i < Math.min(5, presets.size()); i++) {
            double amt = presets.get(i);
            m.set(10 + i, Items.make(Material.GOLD_NUGGET, c("&e&lบริจาค " + GuildEconomy.money(amt)),
                    c("&7หักจากเงินของคุณเข้ากองกลางกิลด์"), c("&aคลิกเพื่อบริจาค")), e -> {
                err(p, pl.guildEco.donate(p, amt));
                openBank(p, back);
            });
        }
        m.set(16, Items.make(Material.NAME_TAG, c("&b&lระบุจำนวนเอง"), c("&7คลิกแล้วพิมพ์จำนวนเงินในแชต")), e ->
                pl.guilds.prompt(p, "bank-prompt-amount", text -> {
                    double amt;
                    try {
                        amt = Double.parseDouble(text.replace(",", ""));
                    } catch (NumberFormatException ex) {
                        pl.send(p, "bank-err-number");
                        openBank(p, back);
                        return;
                    }
                    err(p, pl.guildEco.donate(p, amt));
                    openBank(p, back);
                }));

        m.set(20, Items.make(Material.OAK_SAPLING, c("&a&lกิลด์ทรี"), c("&7อัปเกรดกิลด์ด้วยเงินกองกลาง")),
                e -> openTree(p, () -> openBank(p, back)));
        m.set(22, Items.make(Material.EMERALD, c("&a&lร้านค้ากิลด์"), c("&7ของสำหรับสู้รบ ส่งเข้าคลังกิลด์")),
                e -> openShop(p, () -> openBank(p, back)));
        m.set(24, Items.make(Material.WRITTEN_BOOK, c("&6&lประวัติคลัง"), c("&7ดูการบริจาค/ฝาก/เบิก/ซื้อ")),
                e -> pl.vaultGui.openLog(p, 0, () -> openBank(p, back)));
        nav(m, 36, p, back);
        show(p, m);
    }

    // ================= กิลด์ทรี =================
    private String effectText(Guild g, GuildEconomy.TreeNode n) {
        int lvl = g.treeLevel(n.id);
        return switch (n.id) {
            case "vault" -> "หน้าคลังตอนนี้: " + (pl.vaults.capacity(g) / VaultManager.PAGE) + " หน้า";
            case "members" -> "สมาชิกสูงสุดตอนนี้: " + pl.guilds.maxFor(g) + " คน";
            case "shield" -> "โล่หลังถูกโจมตีเพิ่ม: +" + (lvl * n.perLevel) + " ชม.";
            default -> "";
        };
    }

    public void openTree(Player p, Runnable back) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) {
            pl.send(p, "g-err-no-guild");
            return;
        }
        boolean canUp = pl.guilds.hasRole(g, p.getUniqueId(), "guild.tree.upgrade-min-role", Guild.Role.LEADER);
        Menu m = new Menu(c("&8กิลด์ทรี"), 36);
        m.set(4, Items.make(Material.GOLD_INGOT, c("&6เงินกองกลาง: &f" + GuildEconomy.money(g.bank)),
                c(canUp ? "&aคุณอัปเกรดได้" : "&cเฉพาะผู้มีสิทธิ์ (ค่าเริ่มต้น: หัวหน้า) อัปเกรดได้")), null);

        int[] slots = {11, 13, 15};
        int i = 0;
        for (GuildEconomy.TreeNode n : pl.guildEco.treeNodes()) {
            if (i >= slots.length) break;
            int lvl = g.treeLevel(n.id);
            int max = n.costs.size();
            List<String> lore = new ArrayList<>();
            lore.add(n.desc);
            lore.add(c("&7เลเวล: &f" + lvl + "/" + max));
            lore.add(c("&7" + effectText(g, n)));
            lore.add(c("&8──────────────"));
            if (lvl >= max) lore.add(c("&a✔ อัปเกรดสูงสุดแล้ว"));
            else {
                lore.add(c("&7ค่าอัปเกรดถัดไป: &6" + GuildEconomy.money(n.costs.get(lvl))));
                lore.add(canUp ? c("&aคลิกเพื่ออัปเกรด") : c("&cไม่มีสิทธิ์อัปเกรด"));
            }
            final String id = n.id;
            m.set(slots[i++], Items.make(n.icon, n.name, lore), e -> {
                err(p, pl.guildEco.upgrade(p, id));
                openTree(p, back);
            });
        }
        nav(m, 36, p, back);
        show(p, m);
    }

    // ================= ร้านค้ากิลด์ =================
    public void openShop(Player p, Runnable back) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) {
            pl.send(p, "g-err-no-guild");
            return;
        }
        boolean canBuy = pl.guilds.hasRole(g, p.getUniqueId(), "guild.shop.min-role", Guild.Role.OFFICER);
        double mult = pl.getConfig().getDouble("guild.shop.multiplier", 3.0);
        Menu m = new Menu(c("&8ร้านค้ากิลด์"), 54);
        final int q = shopQty.getOrDefault(p.getUniqueId(), 1);

        int i = 0;
        for (GuildEconomy.ShopItem it : pl.guildEco.shopItems()) {
            if (i >= 45) break;
            double price = pl.guildEco.price(it);
            List<String> lore = new ArrayList<>();
            lore.add(c("&7จำนวนต่อชุด: &f" + it.amount));
            if (it.type.equals("TERRITORY_FLAG")) {
                lore.add(c("&e⚑ จำกัด 1 ชิ้นต่อกิลด์ (รวมที่ปักแล้ว)"));
                lore.add(g.flagRegion != null ? c("&cกิลด์ของคุณมีธงอาณาเขตที่ปักแล้ว")
                        : g.flagIssued ? c("&cกิลด์ของคุณได้รับธงแล้ว (ยังไม่ได้ปัก)") : c("&aซื้อได้"));
            } else if (it.weeklyStock > 0) {
                int rem = pl.guildEco.remaining(g, it);
                lore.add(c("&7สต็อกสัปดาห์นี้: " + (rem > 0 ? "&f" : "&c") + rem + "&7/" + it.weeklyStock));
            }
            if (price <= 0) {
                lore.add(c("&cยังไม่ได้ตั้งราคา"));
            } else {
                lore.add(c("&7ราคาต่อชุด: &6" + GuildEconomy.money(price)));
                if (it.price <= 0 && it.serverPrice > 0) {
                    lore.add(c("&8(ร้านค้าเซิร์ฟเวอร์ " + GuildEconomy.money(it.serverPrice) + " × " + mult + ")"));
                }
                lore.add(c("&8──────────────"));
                lore.add(canBuy ? c("&aคลิก = ซื้อ " + q + " ชุด (ราคารวม " + GuildEconomy.money(price * q) + ")") : c("&cเฉพาะรองหัวหน้าขึ้นไปซื้อได้"));
                lore.add(c("&7ของจะถูกส่งเข้า &fคลังกิลด์"));
            }
            m.set(i++, Items.make(it.icon, it.name, lore), e -> {
                if (price <= 0) return;
                err(p, pl.guildEco.buy(p, it, q));
                openShop(p, back);
            });
        }
        if (i == 0) m.set(22, Items.make(Material.BARRIER, c("&7ยังไม่มีสินค้าในร้าน"), c("&8ผู้ดูแล: ตรวจ guild.shop.items ใน jasminesiege.yml")), null);

        m.set(49, Items.make(Material.GOLD_INGOT, c("&6เงินกองกลาง: &f" + GuildEconomy.money(g.bank)),
                c("&7ช่องคลังที่ใช้: &f" + pl.vaults.get(g.id).used() + "/" + pl.vaults.capacity(g)),
                c("&7สต็อกสัปดาห์รีเซ็ตใน: &f" + JasmineSiege.fmt(pl.guildEco.nextResetMs() - System.currentTimeMillis()))), null);
        m.set(47, Items.make(Material.COMPARATOR, c("&b&lจำนวนที่ซื้อต่อคลิก: &f" + q + " ชุด"),
                c("&7คลิกเพื่อสลับ 1 → 5 → 10")), e -> {
            shopQty.put(p.getUniqueId(), q == 1 ? 5 : q == 5 ? 10 : 1);
            openShop(p, back);
        });
        int row = 45;
        if (back != null) m.set(row + 3, Items.make(Material.ARROW, c("&e&l« ย้อนกลับ"), c("&7กลับไปหน้าก่อนหน้า")), e -> back.run());
        m.set(row + 5, Items.make(Material.BARRIER, c("&c&l✖ ออกจากเมนู"), c("&7ปิดหน้าต่างนี้")), e -> p.closeInventory());
        show(p, m);
    }
}
