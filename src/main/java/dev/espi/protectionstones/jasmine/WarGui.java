package dev.espi.protectionstones.jasmine;

import dev.espi.protectionstones.PSRegion;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.text.SimpleDateFormat;
import java.util.*;

/** เมนูสงครามทั้งหมด: สถานะสงคราม, คำขอประกาศสงคราม, ประวัติแพ้-ชนะ, โล่ป้องกัน */
public class WarGui {
    private final JasmineSiege pl;

    public WarGui(JasmineSiege pl) {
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

    /** แถวล่างสุด: ย้อนกลับ + ออกจากเมนู (back = null → เหลือแค่ปุ่มออก) */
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

    private String date(long t) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm").format(new Date(t));
    }

    private long left(War w, long now) {
        return switch (w.state) {
            case PENDING -> w.acceptDeadline - now;
            case SCHEDULED -> w.startAt - now;
            case ACTIVE -> w.endAt - now;
        };
    }

    private List<War> warsOf(Player p, boolean pending) {
        List<War> out = new ArrayList<>();
        for (War w : pl.data.wars.values()) {
            if ((w.state == War.State.PENDING) != pending) continue;
            if (pl.wars.isParticipant(p.getUniqueId(), w)) out.add(w);
        }
        return out;
    }

    /** 1 = ฝ่ายโจมตี, 2 = ฝ่ายป้องกัน, 0 = ไม่เกี่ยวข้อง */
    private int side(WarRecord r, UUID u, UUID gid) {
        if (r.attackerSide.contains(u) || (gid != null && gid.equals(r.attackerGuild))) return 1;
        if (r.defenderSide.contains(u) || (gid != null && gid.equals(r.defenderGuild))) return 2;
        return 0;
    }

    private List<WarRecord> recordsOf(Player p) {
        UUID gid = pl.guilds.guildIdOf(p.getUniqueId());
        List<WarRecord> out = new ArrayList<>();
        for (int i = pl.data.history.size() - 1; i >= 0; i--) { // ใหม่ -> เก่า
            WarRecord r = pl.data.history.get(i);
            if (side(r, p.getUniqueId(), gid) != 0) out.add(r);
        }
        return out;
    }

    /** true = ชนะ, false = แพ้, null = ไม่นับ (แอดมินยุติ) */
    private Boolean won(WarRecord r, int side) {
        if (r.outcome == WarRecord.Outcome.ADMIN_END) return null;
        return (side == 1 && r.outcome == WarRecord.Outcome.ATTACKER_WIN)
                || (side == 2 && r.outcome == WarRecord.Outcome.DEFENDER_WIN);
    }

    // ================= เมนูหลัก =================
    public void openMain(Player p, Runnable back) {
        UUID me = p.getUniqueId();
        UUID gid = pl.guilds.guildIdOf(me);
        Menu m = new Menu(c("&8สงคราม · Jasmine Siege"), 36);

        int running = warsOf(p, false).size();
        int incoming = pl.wars.pendingFor(me, null).size();
        int outgoing = 0;
        for (War w : pl.data.wars.values()) {
            if (w.state == War.State.PENDING && (w.attacker.equals(me) || (gid != null && gid.equals(w.attackerGuild)))) outgoing++;
        }
        int win = 0, lose = 0, other = 0;
        for (WarRecord r : recordsOf(p)) {
            Boolean res = won(r, side(r, me, gid));
            if (res == null) other++;
            else if (res) win++;
            else lose++;
        }

        m.set(10, Items.make(Material.RED_BANNER, c("&c&lสถานะสงคราม"),
                c("&7สงครามที่เกี่ยวข้องกับคุณ: &f" + running),
                c("&aคลิกเพื่อดูรายละเอียด")), e -> openStatus(p, back));
        m.set(12, Items.make(Material.PAPER, c("&e&lคำขอประกาศสงคราม"),
                c("&7ขาเข้า (รอคุณตอบ): &f" + incoming),
                c("&7ขาออก (ที่คุณ/กิลด์ส่งไป): &f" + outgoing),
                c("&aคลิกเพื่อตอบรับ/ปฏิเสธ")), e -> openRequests(p, back));
        m.set(14, Items.make(Material.WRITTEN_BOOK, c("&6&lประวัติแพ้-ชนะ"),
                c("&7ชนะ: &a" + win + " &7| แพ้: &c" + lose + (other > 0 ? " &7| ยุติโดยแอดมิน: &f" + other : "")),
                c("&aคลิกเพื่อดูประวัติ")), e -> openHistory(p, 0, back));
        m.set(16, Items.make(Material.SHIELD, c("&b&lโล่ป้องกันสงคราม"),
                c("&7ดูอาณาเขตที่กำลังพักฟื้นหลังสงคราม"),
                c("&aคลิกเพื่อดู")), e -> openShields(p, back));
        nav(m, 36, p, back);
        show(p, m);
    }

    // ================= สถานะสงคราม =================
    private void openStatus(Player p, Runnable back) {
        Menu m = new Menu(c("&8สถานะสงคราม"), 36);
        long now = System.currentTimeMillis();
        int i = 0;
        for (War w : warsOf(p, false)) {
            if (i >= 27) break;
            boolean atk = pl.wars.isAttackerSide(w, p.getUniqueId());
            Guild ag = w.attackerGuild == null ? null : pl.guilds.get(w.attackerGuild);
            List<String> lore = new ArrayList<>();
            lore.add(c("&7อาณาเขต: &f" + pl.wars.label(w)));
            lore.add(c("&7ฝ่ายของคุณ: " + (atk ? "&cโจมตี" : "&bป้องกัน")));
            lore.add(c("&7ผู้ประกาศ: &f" + pl.name(w.attacker) + (ag != null ? " &7(กิลด์ " + ag.name + ")" : "")));
            lore.add(c("&7สถานะ: &f" + pl.msg("state-" + w.state.name())));
            lore.add(c((w.state == War.State.SCHEDULED ? "&7เริ่มใน: &f" : "&7เหลือ: &f") + JasmineSiege.fmt(left(w, now))));
            if (w.state == War.State.ACTIVE) {
                lore.add(c("&7คะแนน โจมตี &c" + WarManager.score(pl.wars.attackerScore(w))
                        + " &7: ป้องกัน &b" + WarManager.score(pl.wars.defenderScore(w))));
                lore.add(c("&7สังหาร โจมตี &c" + w.attackerKills + " &7/ ป้องกัน &b" + w.defenderKills
                        + " &7| บล็อกที่ทุบ &f" + w.attackerBlocks));
            }
            Material mat = w.state == War.State.ACTIVE ? (atk ? Material.RED_BANNER : Material.BLUE_BANNER) : Material.ORANGE_BANNER;
            m.set(i++, Items.make(mat, c((w.state == War.State.ACTIVE ? "&c⚔ กำลังรบ" : "&6⏳ นับถอยหลัง") + " &f" + pl.wars.label(w)), lore), null);
        }
        if (i == 0) m.set(13, Items.make(Material.LIME_BANNER, c("&aตอนนี้ไม่มีสงคราม")), null);
        nav(m, 36, p, () -> openMain(p, back));
        show(p, m);
    }

    // ================= คำขอประกาศสงคราม =================
    private void openRequests(Player p, Runnable back) {
        UUID me = p.getUniqueId();
        UUID gid = pl.guilds.guildIdOf(me);
        long now = System.currentTimeMillis();
        Menu m = new Menu(c("&8คำขอประกาศสงคราม"), 54);

        m.set(0, Items.make(Material.HOPPER, c("&e&lขาเข้า — รอคุณตอบ"), c("&7เจ้าของอาณาเขตเท่านั้นที่ตอบได้")), null);
        int i = 1;
        for (War w : pl.wars.pendingFor(me, null)) {
            if (i + 2 > 17) break; // 1 คำขอ = 3 ช่อง (ข้อมูล / ตอบรับ / ปฏิเสธ) — ไม่ต้องใช้คลิกขวา รองรับมือถือ/Bedrock
            Guild ag = w.attackerGuild == null ? null : pl.guilds.get(w.attackerGuild);
            m.set(i, Items.make(Material.PAPER, c("&c⚔ " + pl.name(w.attacker) + " &7→ &f" + pl.wars.label(w)),
                    c("&7กิลด์ผู้โจมตี: &f" + (ag == null ? "-" : ag.name)),
                    c("&7ค่าประกาศสงคราม (คุณจะได้รับ): &6" + w.fee),
                    c("&7หมดเวลาใน: &f" + JasmineSiege.fmt(w.acceptDeadline - now)),
                    c("&8ใช้ปุ่มทางขวาเพื่อตอบ")), null);
            m.set(i + 1, Items.make(Material.LIME_CONCRETE, c("&a&l✔ ตอบรับ"),
                    c("&7ตอบรับสงครามจาก &f" + pl.name(w.attacker))), e -> {
                err(p, pl.wars.accept(p, w));
                openRequests(p, back);
            });
            m.set(i + 2, Items.make(Material.RED_CONCRETE, c("&c&l✖ ปฏิเสธ"),
                    c("&7ปฏิเสธและคืนเงินให้ผู้โจมตี")), e -> {
                err(p, pl.wars.decline(p, w));
                openRequests(p, back);
            });
            i += 3;
        }
        if (i == 1) m.set(1, Items.make(Material.BARRIER, c("&7ไม่มีคำขอขาเข้า")), null);

        m.set(27, Items.make(Material.ARROW, c("&e&lขาออก — ที่คุณ/กิลด์ส่งไป"), c("&7ผู้ประกาศเท่านั้นที่ยกเลิกได้")), null);
        int j = 28;
        for (War w : pl.data.wars.values()) {
            if (j > 44) break;
            if (w.state != War.State.PENDING) continue;
            if (!(w.attacker.equals(me) || (gid != null && gid.equals(w.attackerGuild)))) continue;
            boolean mine = w.attacker.equals(me);
            m.set(j++, Items.make(Material.MAP, c("&6➤ " + pl.wars.label(w)),
                    c("&7ผู้ประกาศ: &f" + pl.name(w.attacker)),
                    c("&7รอเจ้าของตอบอีก: &f" + JasmineSiege.fmt(w.acceptDeadline - now)),
                    mine ? c("&cคลิก = ยกเลิกคำขอ (คืนเงิน)") : c("&8เฉพาะผู้ประกาศยกเลิกได้")), e -> {
                if (mine) {
                    err(p, pl.wars.cancelRequest(p, w));
                    openRequests(p, back);
                }
            });
        }
        if (j == 28) m.set(28, Items.make(Material.BARRIER, c("&7ไม่มีคำขอขาออก")), null);

        nav(m, 54, p, () -> openMain(p, back));
        show(p, m);
    }

    // ================= ประวัติ =================
    private void openHistory(Player p, int page, Runnable back) {
        UUID me = p.getUniqueId();
        UUID gid = pl.guilds.guildIdOf(me);
        List<WarRecord> list = recordsOf(p);
        int per = 45;
        int pages = Math.max(1, (list.size() + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        final int pg = page;

        Menu m = new Menu(c("&8ประวัติสงคราม (" + (pg + 1) + "/" + pages + ")"), 54);
        int win = 0, lose = 0;
        for (WarRecord r : list) {
            Boolean res = won(r, side(r, me, gid));
            if (res != null) {
                if (res) win++;
                else lose++;
            }
        }

        for (int i = 0; i < per; i++) {
            int idx = pg * per + i;
            if (idx >= list.size()) break;
            WarRecord r = list.get(idx);
            int sd = side(r, me, gid);
            Boolean res = won(r, sd);
            String title;
            Material mat;
            if (res == null) {
                title = "&7● ยุติโดยแอดมิน";
                mat = Material.GRAY_BANNER;
            } else if (res) {
                title = "&a✔ ชนะ";
                mat = Material.LIME_BANNER;
            } else {
                title = "&c✖ แพ้";
                mat = Material.RED_BANNER;
            }
            List<String> lore = new ArrayList<>();
            lore.add(c("&7อาณาเขต: &f" + r.regionLabel));
            lore.add(c("&7ฝ่ายของคุณ: " + (sd == 1 ? "&cโจมตี" : "&bป้องกัน")));
            lore.add(c("&7ผู้โจมตี: &f" + pl.name(r.attacker) + (r.attackerGuildName.isEmpty() ? "" : " &7(กิลด์ " + r.attackerGuildName + ")")));
            lore.add(c("&7ผู้ป้องกัน: &f" + (r.defenderOwners.isEmpty() ? "-" : r.defenderOwners)
                    + (r.defenderGuildName.isEmpty() ? "" : " &7(กิลด์ " + r.defenderGuildName + ")")));
            lore.add(c("&7คะแนน โจมตี &c" + WarManager.score(r.attackerScore) + " &7: ป้องกัน &b" + WarManager.score(r.defenderScore)));
            lore.add(c("&7สังหาร โจมตี &c" + r.attackerKills + " &7/ ป้องกัน &b" + r.defenderKills + " &7| บล็อกที่ทุบ &f" + r.attackerBlocks));
            lore.add(c("&7ระยะเวลา: &f" + JasmineSiege.fmt(Math.max(0, r.endedAt - r.startedAt))));
            lore.add(c("&7จบเมื่อ: &f" + date(r.endedAt)));
            m.set(i, Items.make(mat, c(title + " &f" + r.regionLabel), lore), null);
        }
        if (list.isEmpty()) m.set(22, Items.make(Material.BARRIER, c("&7ยังไม่มีประวัติสงคราม")), null);

        m.set(49, Items.make(Material.BOOK, c("&6&lสรุปของคุณ"),
                c("&7ชนะ: &a" + win), c("&7แพ้: &c" + lose),
                c("&7ทั้งหมด: &f" + list.size() + (gid != null ? " &8(รวมสงครามของกิลด์)" : ""))), null);
        if (pg > 0) m.set(45, Items.make(Material.SPECTRAL_ARROW, c("&e« หน้าก่อน")), e -> openHistory(p, pg - 1, back));
        if (pg < pages - 1) m.set(53, Items.make(Material.SPECTRAL_ARROW, c("&eหน้าถัดไป »")), e -> openHistory(p, pg + 1, back));
        nav(m, 54, p, () -> openMain(p, back));
        show(p, m);
    }

    // ================= โล่ป้องกันสงคราม =================
    private void openShields(Player p, Runnable back) {
        UUID me = p.getUniqueId();
        long now = System.currentTimeMillis();
        Menu m = new Menu(c("&8โล่ป้องกันสงคราม"), 36);
        int i = 0;
        for (DataStore.TData t : new ArrayList<>(pl.data.territories.values())) {
            if (i >= 27) break;
            if (t.shieldUntil <= now) continue;
            PSRegion r = pl.territories.region(t.world, t.region);
            if (r == null) continue;
            boolean mine = r.isOwner(me) || r.isMember(me);
            if (!mine) {
                for (UUID o : r.getOwners()) if (pl.guilds.sameGuild(me, o)) { mine = true; break; }
            }
            if (!mine) continue;
            String name = r.getName() != null && !r.getName().isEmpty() ? r.getName() : t.region;
            m.set(i++, Items.make(Material.SHIELD, c("&b🛡 " + name),
                    c("&7โล่ป้องกันสงครามเหลือ: &f" + JasmineSiege.fmt(t.shieldUntil - now)),
                    c("&7ระหว่างนี้ไม่มีใครประกาศสงครามกับอาณาเขตนี้ได้"),
                    c("&7ใช้ฟื้นฟูทรัพยากรหลังสงคราม")), null);
        }
        if (i == 0) m.set(13, Items.make(Material.BARRIER, c("&7ไม่มีอาณาเขตที่มีโล่ทำงานอยู่")), null);
        nav(m, 36, p, () -> openMain(p, back));
        show(p, m);
    }
}
