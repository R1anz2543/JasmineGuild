package dev.espi.protectionstones.jasmine;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** เมนู GUI ทั้งหมดของระบบกิลด์ */
public class GuildGui {
    private final JasmineSiege pl;

    public GuildGui(JasmineSiege pl) {
        this.pl = pl;
    }

    private GuildManager gm() { return pl.guilds; }
    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private void err(Player p, String key) {
        if (key != null) pl.send(p, key);
    }

    private void show(Player p, Menu m) {
        m.fill(Items.glass());
        p.openInventory(m.getInventory());
    }

    public static String roleName(Guild.Role r) {
        return switch (r) {
            case LEADER -> "หัวหน้า";
            case OFFICER -> "รองหัวหน้า";
            case MEMBER -> "สมาชิก";
        };
    }

    private static final Map<ChatColor, Material> COLOR_MAT = new LinkedHashMap<>();
    private static final Map<ChatColor, String> COLOR_TH = new HashMap<>();
    static {
        Object[][] t = {
                {ChatColor.BLACK, Material.BLACK_WOOL, "ดำ"},
                {ChatColor.DARK_BLUE, Material.BLUE_WOOL, "น้ำเงินเข้ม"},
                {ChatColor.DARK_GREEN, Material.GREEN_WOOL, "เขียวเข้ม"},
                {ChatColor.DARK_AQUA, Material.CYAN_WOOL, "ฟ้าเข้ม"},
                {ChatColor.DARK_RED, Material.RED_WOOL, "แดงเข้ม"},
                {ChatColor.DARK_PURPLE, Material.PURPLE_WOOL, "ม่วง"},
                {ChatColor.GOLD, Material.ORANGE_WOOL, "ทอง"},
                {ChatColor.GRAY, Material.LIGHT_GRAY_WOOL, "เทา"},
                {ChatColor.DARK_GRAY, Material.GRAY_WOOL, "เทาเข้ม"},
                {ChatColor.BLUE, Material.LIGHT_BLUE_WOOL, "น้ำเงิน"},
                {ChatColor.GREEN, Material.LIME_WOOL, "เขียว"},
                {ChatColor.AQUA, Material.LIGHT_BLUE_CONCRETE, "ฟ้า"},
                {ChatColor.RED, Material.RED_CONCRETE, "แดง"},
                {ChatColor.LIGHT_PURPLE, Material.MAGENTA_WOOL, "ชมพู"},
                {ChatColor.YELLOW, Material.YELLOW_WOOL, "เหลือง"},
                {ChatColor.WHITE, Material.WHITE_WOOL, "ขาว"}
        };
        for (Object[] r : t) {
            COLOR_MAT.put((ChatColor) r[0], (Material) r[1]);
            COLOR_TH.put((ChatColor) r[0], (String) r[2]);
        }
    }

    /**
     * ปุ่มนำทางแถวล่างสุดของทุกเมนู: ย้อนกลับ + ออกจากเมนู
     * (ถ้าไม่มีหน้าก่อนหน้า ให้ส่ง back = null จะเหลือแค่ปุ่มออกตรงกลาง)
     */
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

    // ================= เมนูหลัก =================
    public void openMain(Player p) {
        Guild g = gm().guildOf(p.getUniqueId());
        if (g == null) openNoGuild(p);
        else openGuildMain(p, g);
    }

    private void openNoGuild(Player p) {
        Menu m = new Menu(c("&8กิลด์"), 27);
        double cost = pl.getConfig().getDouble("guild.create-cost", 0);
        m.set(11, Items.make(Material.EMERALD, c("&a&lสร้างกิลด์"),
                c("&7ตั้งชื่อและแท็กกิลด์ของคุณ"),
                cost > 0 ? c("&7ค่าสร้าง: &e" + cost) : c("&7ฟรี"),
                c("&aคลิกเพื่อเริ่ม")), e -> startCreate(p));
        int n = gm().invitesFor(p.getUniqueId()).size();
        m.set(13, Items.make(Material.WRITABLE_BOOK, c("&e&lคำเชิญที่ได้รับ &7(" + n + ")"),
                c("&7คลิกเพื่อดู/ตอบรับ")), e -> openInvites(p));
        m.set(15, Items.make(Material.BOOK, c("&b&lรายชื่อกิลด์"),
                c("&7ดูกิลด์ทั้งหมดในเซิร์ฟเวอร์")), e -> openGuildList(p));
        nav(m, 27, p, null);
        show(p, m);
    }

    private void startCreate(Player p) {
        gm().prompt(p, "g-prompt-name", name -> {
            String er = gm().checkName(name);
            if (er != null) {
                pl.send(p, er);
                return;
            }
            gm().prompt(p, "g-prompt-tag", tag -> {
                String t = tag.equals("-") ? gm().autoTag(name) : tag;
                String err = gm().create(p, name, t);
                if (err != null) pl.send(p, err);
                else pl.send(p, "g-created", "name", name);
                openMain(p);
            });
        });
    }

    private void openGuildMain(Player p, Guild g) {
        UUID me = p.getUniqueId();
        Guild.Role role = g.roleOf(me);
        boolean officer = role != null && role != Guild.Role.MEMBER;
        boolean leader = role == Guild.Role.LEADER;
        Runnable self = () -> openMain(p);

        Menu m = new Menu(g.color + "กิลด์ " + g.name, 54);

        int wars = 0;
        for (War w : pl.data.wars.values()) if (pl.wars.involvesGuild(w, g.id)) wars++;
        UUID ld = g.leader();
        m.set(10, Items.make(Material.BOOK, c("&6&lข้อมูลกิลด์"),
                c("&7ชื่อ: ") + g.color + g.name,
                c("&7แท็ก: ") + g.color + "[" + g.tag + "]",
                c("&7หัวหน้า: &f" + (ld == null ? "?" : pl.name(ld))),
                c("&7สมาชิก: &f" + g.members.size() + "/" + gm().maxFor(g)),
                c("&7ตำแหน่งของคุณ: &f" + (role == null ? "?" : roleName(role))),
                c("&7เงินกองกลาง: &6" + GuildEconomy.money(g.bank)),
                c("&7ธงอาณาเขต: " + (g.flagRegion != null ? "&aปักแล้ว" : g.flagIssued ? "&eมีไอเทม (ยังไม่ได้ปัก)" : "&7ยังไม่มี")),
                c("&7สงครามที่เกี่ยวข้อง: &f" + wars),
                c("&7ยิงเพื่อนในกิลด์: " + (g.friendlyFire ? "&cเปิด" : "&aปิด"))), null);

        m.set(12, Items.make(Material.PLAYER_HEAD, c("&e&lสมาชิก"),
                c("&7ดูรายชื่อ / จัดการสมาชิก")), e -> openMembers(p, g));

        m.set(14, Items.make(Material.NAME_TAG, c("&a&lเชิญผู้เล่น"),
                c("&7เลือกผู้เล่นออนไลน์เพื่อเชิญ"),
                officer ? c("&aคลิกเพื่อเลือก") : c("&cเฉพาะรองหัวหน้าขึ้นไป")), e -> {
            if (officer) openInvitePicker(p);
            else pl.send(p, "g-err-rank");
        });

        m.set(16, Items.make(Material.PAINTING, c("&d&lปรับแต่งทีม"),
                c("&7สีทีม / แท็ก / ยิงเพื่อน"),
                leader ? c("&aคลิกเพื่อปรับแต่ง") : c("&cเฉพาะหัวหน้า")), e -> {
            if (leader) openCustomize(p);
            else pl.send(p, "g-err-rank");
        });

        // ---- คลัง / เงิน / ร้านค้า / ทรี ----
        GuildVault v = pl.vaults.get(g.id);
        m.set(19, Items.make(Material.CHEST, c("&6&lคลังกิลด์"),
                c("&7ใช้ช่อง: &f" + v.used() + "/" + pl.vaults.capacity(g)),
                c("&7ฝากของ / เบิกของ (บันทึกประวัติทุกครั้ง)"),
                c("&aคลิกเพื่อเปิดคลัง")), e -> pl.vaultGui.open(p, 0, self));

        m.set(21, Items.make(Material.GOLD_INGOT, c("&e&lธนาคารกิลด์"),
                c("&7เงินกองกลาง: &6" + GuildEconomy.money(g.bank)),
                c("&7บริจาคเงินเข้ากิลด์"),
                c("&aคลิกเพื่อเปิด")), e -> pl.bankGui.openBank(p, self));

        m.set(23, Items.make(Material.EMERALD, c("&a&lร้านค้ากิลด์"),
                c("&7ของสำหรับสู้รบ (ซื้อด้วยเงินกองกลาง)"),
                c("&7ของจะเข้าคลังกิลด์"),
                c("&aคลิกเพื่อเปิดร้าน")), e -> pl.bankGui.openShop(p, self));

        m.set(25, Items.make(Material.OAK_SAPLING, c("&2&lกิลด์ทรี"),
                c("&7อัปเกรดคลัง / สมาชิก / โล่ป้องกันสงคราม"),
                c("&aคลิกเพื่อดู")), e -> pl.bankGui.openTree(p, self));

        m.set(28, Items.make(Material.WRITTEN_BOOK, c("&6&lประวัติคลัง"),
                c("&7ใครฝาก/เบิก/บริจาค/ซื้ออะไร"),
                c("&aคลิกเพื่อดู")), e -> pl.vaultGui.openLog(p, 0, self));

        m.set(30, Items.make(Material.RED_BANNER, c("&c&lสงคราม"),
                c("&7สถานะสงคราม / คำขอ / ประวัติแพ้-ชนะ / โล่")), e ->
                pl.warGui.openMain(p, self));

        boolean chat = gm().inChatMode(me);
        m.set(32, Items.make(chat ? Material.LIME_DYE : Material.GRAY_DYE, c("&b&lแชตกิลด์: " + (chat ? "&aเปิด" : "&7ปิด")),
                c("&7เมื่อเปิด ข้อความที่พิมพ์จะส่งเฉพาะสมาชิกกิลด์")), e -> {
            gm().toggleChat(p);
            openMain(p);
        });

        double price = pl.getConfig().getDouble("raid-flag.price", 0);
        m.set(34, Items.make(Material.GOLDEN_SWORD, c("&6&lซื้อธง Raid (เงินส่วนตัว)"),
                price > 0 ? c("&7ราคา: &e" + price) : c("&7ไม่เปิดให้ซื้อ (ขอจากแอดมิน)"),
                officer ? c("&aคลิกเพื่อซื้อ") : c("&cเฉพาะรองหัวหน้าขึ้นไป")), e -> {
            if (!officer && !pl.getConfig().getBoolean("guild.members-can-declare", false)) {
                pl.send(p, "g-err-rank");
                return;
            }
            err(p, pl.buyRaid(p));
        });

        m.set(38, Items.make(Material.OAK_DOOR, c("&c&lออกจากกิลด์"), c("&7คลิกเพื่อยืนยัน")),
                e -> confirm(p, "&8ออกจากกิลด์?", "&7คุณจะออกจาก " + g.name,
                        () -> {
                            err(p, gm().leave(p));
                            openMain(p);
                        }, () -> openMain(p)));

        if (leader) {
            m.set(42, Items.make(Material.TNT, c("&4&lยุบกิลด์"), c("&cลบกิลด์ถาวร!"),
                    c("&7ต้องเบิกของในคลังออกให้หมดก่อน"), c("&7เงินกองกลางที่เหลือจะสูญหาย")),
                    e -> confirm(p, "&4ยุบกิลด์?", "&cกิลด์จะถูกลบถาวร",
                            () -> {
                                err(p, gm().disband(p));
                                openMain(p);
                            }, () -> openMain(p)));
        }
        nav(m, 54, p, null);
        show(p, m);
    }

    // ================= สมาชิก =================
    public void openMembers(Player p, Guild g) {
        Menu m = new Menu(c("&8สมาชิก (" + g.members.size() + "/" + gm().maxFor(g) + ")"), 54);
        Guild.Role my = g.roleOf(p.getUniqueId());

        List<Map.Entry<UUID, Guild.Role>> list = new ArrayList<>(g.members.entrySet());
        list.sort(Comparator.comparingInt((Map.Entry<UUID, Guild.Role> en) -> -en.getValue().rank)
                .thenComparing(en -> pl.name(en.getKey()), String.CASE_INSENSITIVE_ORDER));

        int i = 0;
        for (Map.Entry<UUID, Guild.Role> en : list) {
            if (i >= 45) break;
            UUID u = en.getKey();
            OfflinePlayer op = Bukkit.getOfflinePlayer(u);
            boolean manage = !u.equals(p.getUniqueId()) && my != null && my.rank > en.getValue().rank;
            List<String> lore = new ArrayList<>();
            lore.add(c("&7ตำแหน่ง: &f" + roleName(en.getValue())));
            lore.add(op.isOnline() ? c("&aออนไลน์") : c("&8ออฟไลน์"));
            if (manage) lore.add(c("&eคลิกเพื่อจัดการ"));
            m.set(i++, Items.head(op, c("&f" + pl.name(u)), lore), manage ? e -> openManage(p, g, u) : null);
        }
        nav(m, 54, p, () -> openMain(p));
        show(p, m);
    }

    private void backToMembers(Player p) {
        Guild g = gm().guildOf(p.getUniqueId());
        if (g == null) openMain(p);
        else openMembers(p, g);
    }

    private void openManage(Player p, Guild g, UUID target) {
        Guild.Role mine = g.roleOf(p.getUniqueId());
        Guild.Role theirs = g.roleOf(target);
        if (mine == null || theirs == null) {
            openMain(p);
            return;
        }
        String name = pl.name(target);
        Menu m = new Menu(c("&8จัดการ " + name), 27);
        m.set(4, Items.head(Bukkit.getOfflinePlayer(target), c("&f" + name),
                List.of(c("&7ตำแหน่ง: &f" + roleName(theirs)))), null);

        if (mine == Guild.Role.LEADER && theirs == Guild.Role.MEMBER) {
            m.set(10, Items.make(Material.LIME_DYE, c("&a&lเลื่อนเป็นรองหัวหน้า")), e -> {
                err(p, gm().promote(p, target));
                backToMembers(p);
            });
        }
        if (mine == Guild.Role.LEADER && theirs == Guild.Role.OFFICER) {
            m.set(12, Items.make(Material.ORANGE_DYE, c("&6&lลดเป็นสมาชิก")), e -> {
                err(p, gm().demote(p, target));
                backToMembers(p);
            });
        }
        m.set(14, Items.make(Material.IRON_BOOTS, c("&c&lเตะออกจากกิลด์")),
                e -> confirm(p, "&8เตะ " + name + "?", "&7ออกจากกิลด์ทันที",
                        () -> {
                            err(p, gm().kick(p, target));
                            backToMembers(p);
                        }, () -> backToMembers(p)));
        if (mine == Guild.Role.LEADER) {
            m.set(16, Items.make(Material.GOLDEN_HELMET, c("&6&lโอนหัวหน้า"), c("&7คุณจะกลายเป็นรองหัวหน้า")),
                    e -> confirm(p, "&8โอนหัวหน้าให้ " + name + "?", "&7ย้อนกลับเองไม่ได้",
                            () -> {
                                err(p, gm().transfer(p, target));
                                openMain(p);
                            }, () -> backToMembers(p)));
        }
        nav(m, 27, p, () -> backToMembers(p));
        show(p, m);
    }

    // ================= เชิญ / คำเชิญ =================
    private void openInvitePicker(Player p) {
        Menu m = new Menu(c("&8เชิญผู้เล่น"), 54);
        int i = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (i >= 45) break;
            if (t.getUniqueId().equals(p.getUniqueId()) || gm().guildOf(t.getUniqueId()) != null) continue;
            m.set(i++, Items.head(t, c("&f" + t.getName()), List.of(c("&aคลิกเพื่อเชิญ"))), e -> {
                err(p, gm().invite(p, t));
                p.closeInventory();
            });
        }
        if (i == 0) m.set(22, Items.make(Material.BARRIER, c("&cไม่มีผู้เล่นที่เชิญได้ตอนนี้")), null);
        nav(m, 54, p, () -> openMain(p));
        show(p, m);
    }

    private void openInvites(Player p) {
        Menu m = new Menu(c("&8คำเชิญของคุณ"), 54);
        int i = 0;
        for (GuildManager.Invite inv : gm().invitesFor(p.getUniqueId())) {
            if (i + 2 >= 45) break;
            Guild g = gm().get(inv.guild);
            if (g == null) continue;
            long left = Math.max(0, inv.expires - System.currentTimeMillis());
            m.set(i, Items.make(Material.PAPER, g.color + g.name + c(" &7[" + g.tag + "]"),
                    c("&7เชิญโดย: &f" + pl.name(inv.inviter)),
                    c("&7สมาชิก: &f" + g.members.size() + "/" + gm().maxFor(g)),
                    c("&7หมดอายุใน: &f" + JasmineSiege.fmt(left)),
                    c("&8ใช้ปุ่มทางขวาเพื่อตอบ")), null);
            m.set(i + 1, Items.make(Material.LIME_CONCRETE, c("&a&l✔ เข้าร่วม"), c("&7เข้าร่วมกิลด์ " + g.name)), e -> {
                String er = gm().accept(p, g.id);
                err(p, er);
                if (er == null) pl.send(p, "g-welcome", "guild", g.name);
                openMain(p);
            });
            m.set(i + 2, Items.make(Material.RED_CONCRETE, c("&c&l✖ ปฏิเสธ"), c("&7ปฏิเสธคำเชิญ")), e -> {
                err(p, gm().decline(p, g.id));
                openMain(p);
            });
            i += 3; // 1 คำเชิญ = 3 ช่อง (ข้อมูล / เข้าร่วม / ปฏิเสธ) — ไม่ต้องใช้คลิกขวา รองรับมือถือ/Bedrock
        }
        if (i == 0) m.set(22, Items.make(Material.BARRIER, c("&7ไม่มีคำเชิญ")), null);
        nav(m, 54, p, () -> openMain(p));
        show(p, m);
    }

    private void openGuildList(Player p) {
        Menu m = new Menu(c("&8กิลด์ทั้งหมด"), 54);
        List<Guild> list = new ArrayList<>(gm().all());
        list.sort((a, b) -> b.members.size() - a.members.size());
        int i = 0;
        for (Guild g : list) {
            if (i >= 45) break;
            UUID ld = g.leader();
            m.set(i++, Items.make(Material.WHITE_BANNER, g.color + g.name + c(" &7[" + g.tag + "]"),
                    c("&7หัวหน้า: &f" + (ld == null ? "?" : pl.name(ld))),
                    c("&7สมาชิก: &f" + g.members.size() + "/" + gm().maxFor(g))), null);
        }
        if (i == 0) m.set(22, Items.make(Material.BARRIER, c("&7ยังไม่มีกิลด์")), null);
        nav(m, 54, p, () -> openMain(p));
        show(p, m);
    }

    // ================= ปรับแต่งทีม (vanilla team) =================
    private void openCustomize(Player p) {
        Guild g = gm().guildOf(p.getUniqueId());
        if (g == null) {
            openMain(p);
            return;
        }
        Menu m = new Menu(c("&8ปรับแต่งทีม"), 45);

        int slot = 9;
        for (Map.Entry<ChatColor, Material> en : COLOR_MAT.entrySet()) {
            if (slot == 17) slot = 18;
            ChatColor col = en.getKey();
            boolean cur = g.color == col;
            m.set(slot++, Items.make(en.getValue(), col + "■ " + COLOR_TH.getOrDefault(col, col.name()) + (cur ? c(" &7(ใช้อยู่)") : ""),
                    c("&7คลิกเพื่อเปลี่ยนสีทีม")), e -> {
                err(p, gm().setColor(p, col));
                openCustomize(p);
            });
        }

        m.set(29, Items.make(Material.OAK_SIGN, c("&e&lเปลี่ยนแท็ก"),
                c("&7ปัจจุบัน: ") + g.color + "[" + g.tag + "]", c("&aคลิกแล้วพิมพ์แท็กใหม่ในแชต")), e ->
                gm().prompt(p, "g-prompt-newtag", tag -> {
                    err(p, gm().setTag(p, tag));
                    openCustomize(p);
                }));

        m.set(31, Items.make(g.friendlyFire ? Material.IRON_SWORD : Material.SHIELD,
                c("&c&lยิงเพื่อนในกิลด์: " + (g.friendlyFire ? "&cเปิด" : "&aปิด")),
                c("&7(ใช้ระบบ Friendly Fire ของทีม Minecraft)"), c("&aคลิกเพื่อสลับ")), e -> {
            err(p, gm().toggleFriendlyFire(p));
            openCustomize(p);
        });

        nav(m, 45, p, () -> openMain(p));
        show(p, m);
    }

    // ================= ยืนยัน =================
    private void confirm(Player p, String title, String desc, Runnable yes, Runnable no) {
        Menu m = new Menu(c(title), 27);
        m.set(11, Items.make(Material.LIME_WOOL, c("&a&lยืนยัน"), c(desc)), e -> yes.run());
        m.set(15, Items.make(Material.RED_WOOL, c("&c&lยกเลิก")), e -> no.run());
        nav(m, 27, p, no);
        show(p, m);
    }
}
