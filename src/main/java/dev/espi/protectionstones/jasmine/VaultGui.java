package dev.espi.protectionstones.jasmine;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * หน้าต่างคลังกิลด์ + ประวัติคลัง
 * ทุกคลิกถูกยกเลิกแล้วจัดการเอง (คลิกไอเทมในกระเป๋า = ฝาก, คลิกไอเทมในคลัง = เบิก)
 * เพื่อให้บันทึกประวัติได้ครบทุกครั้งและกัน dupe จากการลาก/สลับช่อง
 */
public class VaultGui {
    private static final int PAGE = VaultManager.PAGE;

    private final JasmineSiege pl;
    private final Map<UUID, Integer> typeFilter = new HashMap<>();   // 0 ทั้งหมด, 1 ฝาก/เบิกของ, 2 เงิน/ร้านค้า/ทรี
    private final Map<UUID, String> playerFilter = new HashMap<>();
    /** ผู้เล่นที่เปิดโหมด "ทีละ 1 ชิ้น" (สำหรับคนที่คลิกขวาไม่ได้ เช่น มือถือ/Bedrock) */
    private final Set<UUID> oneMode = new HashSet<>();

    public VaultGui(JasmineSiege pl) {
        this.pl = pl;
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static String date(long t) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm:ss").format(new Date(t));
    }

    // ================= คลัง =================
    public void open(Player p, int page, Runnable back) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) {
            pl.send(p, "g-err-no-guild");
            return;
        }
        int pages = Math.max(1, pl.vaults.capacity(g) / PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        VaultHolder h = new VaultHolder(g.id, page, c("&8คลังกิลด์ — หน้า " + (page + 1) + "/" + pages));
        h.back = back;
        render(h, p);
        p.openInventory(h.getInventory());
    }

    private void render(VaultHolder h, Player viewer) {
        Guild g = pl.guilds.get(h.guildId);
        if (g == null) return;
        GuildVault v = pl.vaults.get(h.guildId);
        int cap = pl.vaults.capacity(g);
        int pages = Math.max(1, cap / PAGE);
        Inventory inv = h.getInventory();

        for (int i = 0; i < PAGE; i++) {
            ItemStack s = v.items.get(h.page * PAGE + i);
            inv.setItem(i, s == null ? null : s.clone());
        }
        ItemStack gl = Items.glass();
        for (int i = PAGE; i < 54; i++) inv.setItem(i, gl);

        if (h.page > 0) inv.setItem(45, Items.make(Material.SPECTRAL_ARROW, c("&e« หน้าก่อน")));
        if (h.page < pages - 1) inv.setItem(53, Items.make(Material.SPECTRAL_ARROW, c("&eหน้าถัดไป »")));
        inv.setItem(46, Items.make(Material.WRITTEN_BOOK, c("&6&lประวัติคลัง"), c("&7ดูว่าใครฝาก/เบิก/บริจาค/ซื้ออะไร"), c("&aคลิกเพื่อเปิด")));
        boolean one = oneMode.contains(viewer.getUniqueId());
        inv.setItem(47, Items.make(Material.COMPARATOR, c("&b&lโหมดฝาก/เบิก: &f" + (one ? "ทีละ 1 ชิ้น" : "ทั้งกอง")),
                c("&7คลิกเพื่อสลับโหมด"),
                c("&8(สำหรับมือถือ/Bedrock ที่คลิกขวาไม่ได้)")));
        if (h.back != null) inv.setItem(48, Items.make(Material.ARROW, c("&e&l« ย้อนกลับ"), c("&7กลับไปหน้าก่อนหน้า")));

        UUID me = viewer.getUniqueId();
        boolean dep = pl.guilds.hasRole(g, me, "guild.vault.min-role-deposit", Guild.Role.MEMBER);
        boolean wd = pl.guilds.hasRole(g, me, "guild.vault.min-role-withdraw", Guild.Role.OFFICER);
        inv.setItem(49, Items.make(Material.CHEST, c("&6&lคลังกิลด์ " + g.color + g.name),
                c("&7ใช้ช่อง: &f" + v.used() + "/" + cap),
                c("&7คุณฝากได้: " + (dep ? "&a✔" : "&c✖") + " &7| เบิกได้: " + (wd ? "&a✔" : "&c✖")),
                c("&8──────────────"),
                c("&eคลิกไอเทมในกระเป๋าคุณ &7= ฝากทั้งกอง"),
                c("&e   คลิกขวา &7= ฝาก 1 ชิ้น"),
                c("&eคลิกไอเทมในคลัง &7= เบิกทั้งกอง"),
                c("&e   คลิกขวา &7= เบิก 1 ชิ้น"),
                c("&8ทุกการฝาก/เบิกถูกบันทึกประวัติ")));
        inv.setItem(50, Items.make(Material.BARRIER, c("&c&l✖ ออกจากเมนู"), c("&7ปิดหน้าต่างนี้")));
    }

    /** อัปเดตหน้าต่างคลังของทุกคนที่เปิดอยู่ */
    public void refreshViewers(UUID gid) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof VaultHolder h && h.guildId.equals(gid)) {
                render(h, p);
                p.updateInventory();
            }
        }
    }

    // ================= จัดการคลิก =================
    public void handleClick(InventoryClickEvent e, VaultHolder h) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null || !g.id.equals(h.guildId)) {
            Bukkit.getScheduler().runTask(pl.plugin(), () -> p.closeInventory());
            return;
        }
        Inventory clicked = e.getClickedInventory();
        if (clicked == null) return;
        ClickType ct = e.getClick();
        boolean basic = ct == ClickType.LEFT || ct == ClickType.RIGHT
                || ct == ClickType.SHIFT_LEFT || ct == ClickType.SHIFT_RIGHT;
        if (!basic) return;

        boolean one = ct == ClickType.RIGHT || oneMode.contains(p.getUniqueId());
        if (clicked.equals(e.getView().getTopInventory())) {
            int slot = e.getSlot();
            if (slot >= PAGE) {
                navClick(p, h, slot);
                return;
            }
            withdraw(p, g, h, h.page * PAGE + slot, one);
        } else {
            InventoryType.SlotType st = e.getSlotType();
            if (st == InventoryType.SlotType.ARMOR || st == InventoryType.SlotType.CRAFTING
                    || st == InventoryType.SlotType.RESULT) return;
            deposit(p, g, clicked, e.getSlot(), one);
        }
    }

    private void navClick(Player p, VaultHolder h, int slot) {
        Guild g = pl.guilds.get(h.guildId);
        int pages = g == null ? 1 : Math.max(1, pl.vaults.capacity(g) / PAGE);
        if (slot == 45 && h.page > 0) {
            Bukkit.getScheduler().runTask(pl.plugin(), () -> open(p, h.page - 1, h.back));
        } else if (slot == 53 && h.page < pages - 1) {
            Bukkit.getScheduler().runTask(pl.plugin(), () -> open(p, h.page + 1, h.back));
        } else if (slot == 46) {
            Bukkit.getScheduler().runTask(pl.plugin(), () -> openLog(p, 0, () -> open(p, h.page, h.back)));
        } else if (slot == 47) {
            if (!oneMode.remove(p.getUniqueId())) oneMode.add(p.getUniqueId());
            render(h, p);
            p.updateInventory();
        } else if (slot == 48 && h.back != null) {
            Bukkit.getScheduler().runTask(pl.plugin(), h.back);
        } else if (slot == 50) {
            Bukkit.getScheduler().runTask(pl.plugin(), () -> p.closeInventory());
        }
    }

    private VaultLogEntry entry(Player p, VaultLogEntry.Type t, ItemStack it, int amount) {
        VaultLogEntry e = new VaultLogEntry();
        e.time = System.currentTimeMillis();
        e.player = p.getUniqueId();
        e.playerName = p.getName();
        e.type = t;
        e.material = it.getType().name();
        e.itemName = GuildEconomy.itemLabel(it);
        e.amount = amount;
        return e;
    }

    private void withdraw(Player p, Guild g, VaultHolder h, int idx, boolean one) {
        if (!pl.guilds.hasRole(g, p.getUniqueId(), "guild.vault.min-role-withdraw", Guild.Role.OFFICER)) {
            pl.send(p, "vault-err-withdraw-rank");
            return;
        }
        GuildVault v = pl.vaults.get(g.id);
        ItemStack s = v.items.get(idx);
        if (s == null) return;
        ItemStack out = v.take(idx, one ? 1 : s.getAmount());
        if (out == null) return;

        Map<Integer, ItemStack> left = p.getInventory().addItem(out.clone());
        int notGiven = 0;
        for (ItemStack l : left.values()) notGiven += l.getAmount();
        if (notGiven > 0) { // กระเป๋าเต็ม — คืนส่วนที่ไม่ได้รับกลับเข้าช่องเดิม
            ItemStack cur = v.items.get(idx);
            if (cur == null) {
                ItemStack back = out.clone();
                back.setAmount(notGiven);
                v.items.put(idx, back);
            } else {
                cur.setAmount(cur.getAmount() + notGiven);
            }
            pl.send(p, "vault-err-inv-full");
        }
        int moved = out.getAmount() - notGiven;
        if (moved > 0) {
            pl.vaults.record(g.id, entry(p, VaultLogEntry.Type.WITHDRAW, out, moved));
        }
        refreshViewers(g.id);
        p.updateInventory();
    }

    private void deposit(Player p, Guild g, Inventory pinv, int slot, boolean one) {
        if (!pl.guilds.hasRole(g, p.getUniqueId(), "guild.vault.min-role-deposit", Guild.Role.MEMBER)) {
            pl.send(p, "vault-err-deposit-rank");
            return;
        }
        ItemStack it = pinv.getItem(slot);
        if (it == null || it.getType().isAir()) return;
        if (pl.getConfig().getStringList("guild.vault.banned-materials").contains(it.getType().name())) {
            pl.send(p, "vault-err-banned");
            return;
        }
        int amount = one ? 1 : it.getAmount();
        ItemStack put = it.clone();
        put.setAmount(amount);

        GuildVault v = pl.vaults.get(g.id);
        int leftover = v.deposit(put, pl.vaults.capacity(g));
        int moved = amount - leftover;
        if (moved <= 0) {
            pl.send(p, "vault-err-full");
            return;
        }
        if (moved >= it.getAmount()) {
            pinv.setItem(slot, null);
        } else {
            ItemStack rest = it.clone();
            rest.setAmount(it.getAmount() - moved);
            pinv.setItem(slot, rest);
        }
        pl.vaults.record(g.id, entry(p, VaultLogEntry.Type.DEPOSIT, put, moved));
        refreshViewers(g.id);
        p.updateInventory();
    }

    // ================= ประวัติคลัง =================
    public void openLog(Player p, int page, Runnable back) {
        UUID me = p.getUniqueId();
        Guild g = pl.guilds.guildOf(me);
        if (g == null) {
            pl.send(p, "g-err-no-guild");
            return;
        }
        if (!pl.guilds.hasRole(g, me, "guild.vault.min-role-log", Guild.Role.MEMBER)) {
            pl.send(p, "vault-err-log-rank");
            return;
        }
        GuildVault v = pl.vaults.get(g.id);
        int tf = typeFilter.getOrDefault(me, 0);
        String pf = playerFilter.get(me);

        List<VaultLogEntry> list = new ArrayList<>();
        for (int i = v.log.size() - 1; i >= 0; i--) { // ใหม่ -> เก่า
            VaultLogEntry e = v.log.get(i);
            if (tf == 1 && !e.isItemMove()) continue;
            if (tf == 2 && e.isItemMove()) continue;
            if (pf != null && !e.playerName.toLowerCase().contains(pf.toLowerCase())) continue;
            list.add(e);
        }
        int per = 45;
        int pages = Math.max(1, (list.size() + per - 1) / per);
        final int pg = Math.max(0, Math.min(page, pages - 1));

        Menu m = new Menu(c("&8ประวัติคลัง (" + (pg + 1) + "/" + pages + ")"), 54);
        for (int i = 0; i < per; i++) {
            int idx = pg * per + i;
            if (idx >= list.size()) break;
            VaultLogEntry e = list.get(idx);
            Material icon;
            String title;
            switch (e.type) {
                case DEPOSIT -> { title = "&a⬆ ฝากของ"; icon = Material.matchMaterial(e.material); }
                case WITHDRAW -> { title = "&c⬇ เบิกของ"; icon = Material.matchMaterial(e.material); }
                case DONATE -> { title = "&6💰 บริจาคเงิน"; icon = Material.GOLD_INGOT; }
                case SHOP -> { title = "&e🛒 ซื้อจากร้านค้ากิลด์"; icon = Material.matchMaterial(e.material); }
                default -> { title = "&d⭐ อัปเกรดกิลด์ทรี"; icon = Material.EXPERIENCE_BOTTLE; }
            }
            if (icon == null || icon.isAir() || !icon.isItem()) icon = Material.PAPER;

            List<String> lore = new ArrayList<>();
            lore.add(c("&7ผู้เล่น: &f" + e.playerName));
            lore.add(c("&7เวลา: &f" + date(e.time)));
            if (e.type == VaultLogEntry.Type.UPGRADE) {
                lore.add(c("&7รายการ: &f" + e.itemName + " &7→ เลเวล &f" + e.amount));
            } else if (e.type != VaultLogEntry.Type.DONATE) {
                String name = e.itemName.isEmpty() ? e.material : e.itemName + " (" + e.material + ")";
                lore.add(c("&7ไอเทม: &f" + name + " &7× &f" + e.amount));
            }
            if (e.money > 0) lore.add(c("&7จำนวนเงิน: &6" + GuildEconomy.money(e.money)));
            m.set(i, Items.make(icon, c(title), lore), null);
        }
        if (list.isEmpty()) m.set(22, Items.make(Material.BARRIER, c("&7ไม่พบรายการ")), null);

        String[] tfNames = {"ทั้งหมด", "ฝาก/เบิกของ", "เงิน/ร้านค้า/ทรี"};
        m.set(46, Items.make(Material.HOPPER, c("&e&lกรองประเภท: &f" + tfNames[tf]), c("&aคลิกเพื่อสลับ")), e -> {
            typeFilter.put(me, (tf + 1) % 3);
            openLog(p, 0, back);
        });
        m.set(47, Items.make(Material.NAME_TAG, c("&e&lกรองผู้เล่น: &f" + (pf == null ? "ทั้งหมด" : pf)),
                c("&aคลิก = พิมพ์ชื่อผู้เล่น"), c("&8(พิมพ์ - เพื่อล้างตัวกรอง)")), e -> {
            if (e.isRightClick()) {
                playerFilter.remove(me);
                openLog(p, 0, back);
            } else {
                pl.guilds.prompt(p, "vault-prompt-player", text -> {
                    if (text.equals("-")) playerFilter.remove(me);
                    else playerFilter.put(me, text);
                    openLog(p, 0, back);
                });
            }
        });
        if (pf != null) {
            m.set(51, Items.make(Material.MILK_BUCKET, c("&c&lล้างตัวกรองผู้เล่น"), c("&7กลับไปแสดงทุกคน")), e -> {
                playerFilter.remove(me);
                openLog(p, 0, back);
            });
        }
        m.set(49, Items.make(Material.BOOK, c("&6&lสรุป"), c("&7รายการที่แสดง: &f" + list.size()),
                c("&7ทั้งหมดที่เก็บไว้: &f" + v.log.size())), null);
        if (pg > 0) m.set(45, Items.make(Material.SPECTRAL_ARROW, c("&e« หน้าก่อน")), e -> openLog(p, pg - 1, back));
        if (pg < pages - 1) m.set(53, Items.make(Material.SPECTRAL_ARROW, c("&eหน้าถัดไป »")), e -> openLog(p, pg + 1, back));

        int row = 45;
        if (back != null) m.set(row + 3, Items.make(Material.ARROW, c("&e&l« ย้อนกลับ"), c("&7กลับไปหน้าก่อนหน้า")), e -> back.run());
        m.set(row + 5, Items.make(Material.BARRIER, c("&c&l✖ ออกจากเมนู"), c("&7ปิดหน้าต่างนี้")), e -> p.closeInventory());
        m.fill(Items.glass());
        p.openInventory(m.getInventory());
    }
}
