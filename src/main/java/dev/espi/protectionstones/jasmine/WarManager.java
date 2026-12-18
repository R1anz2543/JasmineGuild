package dev.espi.protectionstones.jasmine;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dev.espi.protectionstones.PSRegion;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class WarManager {
    /** flag ที่จะเปิดเป็น ALLOW ชั่วคราวในช่วงสงคราม (เซฟค่าเดิมไว้แล้วคืนตอนจบ) */
    private static final List<StateFlag> FLAGS = List.of(
            Flags.BLOCK_BREAK, Flags.BLOCK_PLACE, Flags.TNT, Flags.CREEPER_EXPLOSION,
            Flags.OTHER_EXPLOSION, Flags.CHEST_ACCESS, Flags.USE, Flags.INTERACT);

    private final JasmineSiege pl;
    private BukkitTask task;

    public WarManager(JasmineSiege pl) {
        this.pl = pl;
    }

    private Map<UUID, War> all() { return pl.data.wars; }
    private FileConfiguration cfg() { return pl.getConfig(); }

    // ---------- lifecycle ----------
    public void start() {
        // รอให้ world/region โหลดครบก่อน แล้วค่อยกู้สถานะสงครามที่ค้างอยู่
        Bukkit.getScheduler().runTask(pl.plugin(), () -> {
            long now = System.currentTimeMillis();
            for (War w : new ArrayList<>(all().values())) {
                if (w.state == War.State.ACTIVE) {
                    if (now >= w.endAt) end(w, false);
                    else makeBar(w);
                }
            }
        });
        task = Bukkit.getScheduler().runTaskTimer(pl.plugin(), () -> tick(), 20L, 20L);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (War w : all().values()) {
            if (w.bar != null) {
                w.bar.removeAll();
                w.bar = null;
            }
        }
    }

    // ---------- lookup ----------
    public War warFor(String world, String regionId) {
        for (War w : all().values()) {
            if (w.world.equals(world) && w.regionId.equals(regionId)) return w;
        }
        return null;
    }

    private ProtectedRegion wgRegion(War w) {
        World bw = Bukkit.getWorld(w.world);
        if (bw == null) return null;
        RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(bw));
        return rm == null ? null : rm.getRegion(w.regionId);
    }

    public War activeWarAt(Location l) {
        if (l.getWorld() == null) return null;
        for (War w : all().values()) {
            if (w.state != War.State.ACTIVE || !w.world.equals(l.getWorld().getName())) continue;
            ProtectedRegion pr = wgRegion(w);
            if (pr != null && pr.contains(BlockVector3.at(l.getBlockX(), l.getBlockY(), l.getBlockZ()))) return w;
        }
        return null;
    }

    public boolean isCoreBlock(Block b) {
        for (War w : all().values()) {
            if (w.state != War.State.ACTIVE) continue;
            if (w.world.equals(b.getWorld().getName())
                    && w.coreX == b.getX() && w.coreY == b.getY() && w.coreZ == b.getZ()) return true;
        }
        return false;
    }

    public Set<UUID> attackers(War w) {
        Set<UUID> s = new HashSet<>(w.allies);
        s.add(w.attacker);
        if (w.attackerGuild != null) {
            Guild g = pl.guilds.get(w.attackerGuild);
            if (g != null) s.addAll(g.members.keySet());
        }
        return s;
    }

    /** เจ้าของ/สมาชิกเขต + สมาชิกกิลด์ของเจ้าของเขต */
    public Set<UUID> defenders(War w) {
        Set<UUID> s = new HashSet<>();
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r == null) return s;
        s.addAll(r.getOwners());
        s.addAll(r.getMembers());
        for (UUID o : r.getOwners()) {
            Guild g = pl.guilds.guildOf(o);
            if (g != null) s.addAll(g.members.keySet());
        }
        return s;
    }

    public Set<UUID> participants(War w) {
        Set<UUID> s = attackers(w);
        s.addAll(defenders(w));
        return s;
    }

    public boolean isAttackerSide(War w, UUID u) {
        if (w.isAttackerSide(u)) return true;
        UUID gid = pl.guilds.guildIdOf(u);
        return gid != null && gid.equals(w.attackerGuild);
    }

    public boolean isParticipant(UUID u, War w) {
        if (isAttackerSide(w, u)) return true;
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r == null) return false;
        if (r.isOwner(u) || r.isMember(u)) return true;
        UUID gid = pl.guilds.guildIdOf(u);
        if (gid != null) {
            for (UUID o : r.getOwners()) if (gid.equals(pl.guilds.guildIdOf(o))) return true;
        }
        return false;
    }

    public boolean involvesGuild(War w, UUID gid) {
        if (gid.equals(w.attackerGuild)) return true;
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r == null) return false;
        for (UUID o : r.getOwners()) if (gid.equals(pl.guilds.guildIdOf(o))) return true;
        return false;
    }

    /** กิลด์นี้อยู่ในสงครามที่ยอมรับแล้ว/กำลังรบ (ล็อกการเข้า-ออกกิลด์) */
    public boolean guildInWar(UUID gid) {
        for (War w : all().values()) {
            if (w.state != War.State.PENDING && involvesGuild(w, gid)) return true;
        }
        return false;
    }

    public List<War> pendingFor(UUID owner, String attackerName) {
        List<War> out = new ArrayList<>();
        for (War w : all().values()) {
            if (w.state != War.State.PENDING) continue;
            PSRegion r = pl.territories.region(w.world, w.regionId);
            if (r == null || !r.isOwner(owner)) continue;
            if (attackerName != null && !pl.name(w.attacker).equalsIgnoreCase(attackerName)) continue;
            out.add(w);
        }
        return out;
    }

    public War attackerWar(UUID attacker) {
        for (War w : all().values()) if (w.attacker.equals(attacker)) return w;
        return null;
    }

    private void tell(Collection<UUID> targets, String key, Object... kv) {
        for (UUID u : targets) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) pl.send(p, key, kv);
        }
    }

    public String label(War w) {
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r != null && r.getName() != null && !r.getName().isEmpty()) return r.getName();
        return w.regionId;
    }

    // ---------- declare / accept / decline ----------
    /** @return null ถ้าสำเร็จ หรือ key ของข้อความ error */
    public String declare(Player a, PSRegion target) {
        if (!pl.territories.isTerritory(target)) return "err-not-territory";
        UUID au = a.getUniqueId();
        if (target.isOwner(au) || target.isMember(au)) return "err-own";
        Guild mg = pl.guilds.guildOf(au);
        if (mg == null) return "flag-err-need-guild"; // ใช้ธง Raid ได้เฉพาะสมาชิกกิลด์
        if (mg != null) {
            if (!cfg().getBoolean("guild.members-can-declare", false)
                    && mg.roleOf(au) == Guild.Role.MEMBER) return "g-err-rank";
            for (UUID o : target.getOwners()) if (mg.members.containsKey(o)) return "err-own-guild";
            for (UUID o : target.getMembers()) if (mg.members.containsKey(o)) return "err-own-guild";
        }
        String world = target.getWorld().getName();
        String id = target.getId();
        if (warFor(world, id) != null) return "err-has-war";
        long now = System.currentTimeMillis();
        if (now < pl.data.territory(world, id).shieldUntil) return "err-shield";
        if (target.getOwners().isEmpty()) return "err-no-owner";

        UUID ag = pl.guilds.guildIdOf(au);
        int mine = 0;
        for (War w : all().values()) {
            if (ag != null ? ag.equals(w.attackerGuild) : w.attacker.equals(au)) mine++;
        }
        if (mine >= cfg().getInt("war.max-active-wars-per-attacker", 1)) return "err-too-many";

        double fee = cfg().getDouble("war.declare-fee", 0);
        if (fee > 0 && pl.economy() == null) return "err-eco";
        if (!pl.charge(a, fee)) return "err-no-money";

        War w = new War(UUID.randomUUID(), world, id, au);
        w.fee = fee;
        w.attackerGuild = ag;
        w.createdAt = now;
        w.acceptDeadline = now + cfg().getLong("war.accept-timeout-minutes", 1440) * 60_000L;
        all().put(w.id, w);
        pl.data.save();

        String time = JasmineSiege.fmt(w.acceptDeadline - now);
        for (UUID o : target.getOwners()) {
            Player op = Bukkit.getPlayer(o);
            if (op != null) sendRequestNotice(op, a.getName(), label(w), time, fee);
        }
        pl.send(a, "declare-ok", "time", time);
        return null;
    }

    private void sendRequestNotice(Player to, String attackerName, String region, String time, double fee) {
        if (Bedrock.is(to)) { // Bedrock ไม่รองรับข้อความแชตที่คลิกได้ — ส่งข้อความธรรมดา + วิธีทำ
            to.sendMessage(pl.msg("prefix")
                    + pl.msg("war-request", "attacker", attackerName, "region", region, "time", time, "fee", fee));
            to.sendMessage(pl.msg("prefix") + pl.msg("bedrock-war-hint"));
            return;
        }
        TextComponent line = new TextComponent(pl.msg("prefix")
                + pl.msg("war-request", "attacker", attackerName, "region", region, "time", time, "fee", fee));
        TextComponent yes = new TextComponent(ChatColor.GREEN + " [ตอบรับ]");
        yes.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/siege accept " + attackerName));
        TextComponent no = new TextComponent(ChatColor.RED + " [ปฏิเสธ]");
        no.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/siege decline " + attackerName));
        TextComponent menu = new TextComponent(ChatColor.YELLOW + " [เปิดเมนูสงคราม]");
        menu.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/siege"));
        line.addExtra(yes);
        line.addExtra(no);
        line.addExtra(menu);
        to.spigot().sendMessage(line);
    }

    /** ผู้ประกาศยกเลิกคำขอของตัวเอง (คืนค่าประกาศสงคราม) */
    public String cancelRequest(Player p, War w) {
        if (w.state != War.State.PENDING) return "err-bad-state";
        if (!w.attacker.equals(p.getUniqueId())) return "err-cancel-not-yours";
        String lbl = label(w);
        PSRegion r = pl.territories.region(w.world, w.regionId);
        pl.pay(p, w.fee);
        all().remove(w.id);
        pl.data.save();
        if (r != null) tell(r.getOwners(), "war-request-cancelled", "attacker", p.getName(), "region", lbl);
        pl.send(p, "war-cancel-ok", "region", lbl);
        return null;
    }

    /** แอดมินยกเลิกสงครามที่ยังไม่เริ่มรบ (PENDING/SCHEDULED) */
    public void cancelWar(War w) {
        Set<UUID> ps = participants(w);
        String lbl = label(w);
        if (w.state == War.State.PENDING) pl.pay(Bukkit.getOfflinePlayer(w.attacker), w.fee);
        if (w.bar != null) {
            w.bar.removeAll();
            w.bar = null;
        }
        all().remove(w.id);
        pl.data.save();
        tell(ps, "war-cancelled-admin", "region", lbl);
    }

    public War findByRegion(String key) {
        for (War w : all().values()) {
            if (w.regionId.equalsIgnoreCase(key) || label(w).equalsIgnoreCase(key)) return w;
        }
        return null;
    }

    // ---------- คะแนนสงคราม ----------
    public double attackerScore(War w) {
        return w.attackerKills * cfg().getDouble("war.score.kill-points", 10)
                + w.attackerBlocks * cfg().getDouble("war.score.block-points", 0.1);
    }

    public double defenderScore(War w) {
        return w.defenderKills * cfg().getDouble("war.score.kill-points", 10)
                + cfg().getDouble("war.score.defender-base-points", 30);
    }

    public static String score(double d) {
        return String.format(Locale.ROOT, "%.1f", d);
    }

    public void onKill(Player killer, Player victim) {
        War w = activeWarAt(victim.getLocation());
        if (w == null) return;
        UUID k = killer.getUniqueId(), v = victim.getUniqueId();
        if (!isParticipant(k, w) || !isParticipant(v, w)) return;
        boolean ka = isAttackerSide(w, k), va = isAttackerSide(w, v);
        if (ka == va) return;
        if (ka) w.attackerKills++;
        else w.defenderKills++;
        pl.data.markDirty();
    }

    public void onBlockBreak(Player p, Location loc) {
        War w = activeWarAt(loc);
        if (w == null || !isAttackerSide(w, p.getUniqueId())) return;
        w.attackerBlocks++;
        pl.data.markDirty();
    }

    public String accept(Player p, War w) {
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r == null || !r.isOwner(p.getUniqueId())) return "err-not-owner";
        if (w.state != War.State.PENDING) return "err-bad-state";
        long now = System.currentTimeMillis();
        w.state = War.State.SCHEDULED;
        w.startAt = now + cfg().getLong("war.prep-minutes", 30) * 60_000L;
        pl.pay(p, w.fee); // ค่าประกาศสงครามตกเป็นของฝ่ายป้องกัน
        pl.data.save();
        tell(participants(w), "war-accepted", "region", label(w), "time", JasmineSiege.fmt(w.startAt - now));
        return null;
    }

    public String decline(Player p, War w) {
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r == null || !r.isOwner(p.getUniqueId())) return "err-not-owner";
        if (w.state != War.State.PENDING) return "err-bad-state";
        pl.pay(Bukkit.getOfflinePlayer(w.attacker), w.fee);
        all().remove(w.id);
        pl.data.save();
        tell(List.of(w.attacker), "war-declined", "region", label(w));
        pl.send(p, "war-declined", "region", label(w));
        return null;
    }

    public String addAlly(War w, Player ally) {
        if (isDefender(ally.getUniqueId(), w)) return "err-ally-defender";
        if (w.allies.size() >= cfg().getInt("war.max-allies", 10)) return "err-ally-max";
        w.allies.add(ally.getUniqueId());
        pl.data.save();
        pl.send(ally, "ally-notified", "region", label(w));
        return null;
    }

    private boolean isDefender(UUID u, War w) {
        return defenders(w).contains(u);
    }

    // ---------- tick ----------
    private int ticks;

    private void tick() {
        ticks++;
        if (pl.data.dirty && ticks % 30 == 0) pl.data.save(); // เซฟคะแนนสงครามเป็นระยะ
        long now = System.currentTimeMillis();
        for (War w : new ArrayList<>(all().values())) {
            if (w.state == War.State.PENDING) {
                if (now >= w.acceptDeadline) {
                    pl.pay(Bukkit.getOfflinePlayer(w.attacker), w.fee);
                    all().remove(w.id);
                    pl.data.save();
                    tell(List.of(w.attacker), "war-expired", "region", label(w));
                }
            } else if (w.state == War.State.SCHEDULED) {
                if (now >= w.startAt) {
                    if (enoughOnline(w)) {
                        begin(w);
                    } else if (now >= w.startAt + cfg().getLong("war.max-start-delay-minutes", 30) * 60_000L) {
                        Set<UUID> ps = participants(w);
                        String lbl = label(w);
                        all().remove(w.id);
                        pl.data.save();
                        tell(ps, "war-cancelled-offline", "region", lbl);
                    } else if (!w.delayNotified) {
                        w.delayNotified = true;
                        tell(participants(w), "war-waiting", "region", label(w));
                    }
                }
            } else if (w.state == War.State.ACTIVE) {
                if (now >= w.endAt) end(w, false);
                else refreshBar(w, now);
            }
        }
    }

    private boolean enoughOnline(War w) {
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r == null) return false;
        int d = 0;
        for (UUID u : defenders(w)) if (Bukkit.getPlayer(u) != null) d++;
        boolean atk = false;
        for (UUID u : attackers(w)) if (Bukkit.getPlayer(u) != null) { atk = true; break; }
        return atk && d >= cfg().getInt("war.min-online-defenders", 1);
    }

    // ---------- begin / end ----------
    private void begin(War w) {
        PSRegion r = pl.territories.region(w.world, w.regionId);
        if (r == null) {
            all().remove(w.id);
            pl.data.save();
            return;
        }
        ProtectedRegion pr = r.getWGRegion();
        if (w.savedFlags.isEmpty()) {
            for (StateFlag f : FLAGS) {
                StateFlag.State cur = pr.getFlag(f);
                w.savedFlags.put(f.getName(), cur == null ? "NONE" : cur.name());
            }
        }
        for (StateFlag f : FLAGS) pr.setFlag(f, StateFlag.State.ALLOW);

        Block core = r.getProtectBlock();
        w.coreX = core.getX();
        w.coreY = core.getY();
        w.coreZ = core.getZ();

        long now = System.currentTimeMillis();
        w.state = War.State.ACTIVE;
        w.startAt = now;
        w.endAt = now + cfg().getLong("war.duration-minutes", 90) * 60_000L;
        makeBar(w);
        pl.data.save();

        String time = JasmineSiege.fmt(w.endAt - now);
        if (cfg().getBoolean("war.broadcast", true)) {
            Bukkit.broadcastMessage(pl.msg("prefix") + pl.msg("war-started", "region", label(w), "time", time));
        } else {
            tell(participants(w), "war-started", "region", label(w), "time", time);
        }
    }

    /**
     * จบสงครามที่กำลังรบ
     * admin = true  → แอดมินยุติเอง (ไม่นับแพ้-ชนะ)
     * admin = false → หมดเวลา ตัดสินจากคะแนน (โจมตีต้องมากกว่าฝ่ายป้องกันจึงชนะ)
     * ทุกกรณีที่สงครามจบ อาณาเขตจะได้ "โล่ป้องกันสงคราม" เพื่อฟื้นฟูทรัพยากร
     */
    public void end(War w, boolean admin) {
        Set<UUID> att = attackers(w);
        Set<UUID> def = defenders(w);
        Set<UUID> all = new HashSet<>(att);
        all.addAll(def);
        PSRegion r = pl.territories.region(w.world, w.regionId);
        String lbl = label(w);
        double as = attackerScore(w), ds = defenderScore(w);
        WarRecord.Outcome oc = admin ? WarRecord.Outcome.ADMIN_END
                : (as > ds ? WarRecord.Outcome.ATTACKER_WIN : WarRecord.Outcome.DEFENDER_WIN);

        restore(w);
        if (w.bar != null) {
            w.bar.removeAll();
            w.bar = null;
        }

        // โล่ป้องกันสงคราม
        long hours = cfg().getLong("war.shield-hours", 48);
        if (admin && !cfg().getBoolean("war.shield-on-admin-end", true)) hours = 0;
        // กิลด์ทรี "ป้อมปราการ": เพิ่มเวลาโล่ให้กิลด์ฝ่ายป้องกัน
        Guild shieldGuild = (r != null && !r.getOwners().isEmpty()) ? pl.guilds.guildOf(r.getOwners().get(0)) : null;
        if (hours > 0 && shieldGuild != null) hours += pl.guildEco.shieldBonus(shieldGuild);
        long now = System.currentTimeMillis();
        if (hours > 0) pl.data.territory(w.world, w.regionId).shieldUntil = now + hours * 3_600_000L;

        // บันทึกประวัติ
        WarRecord rec = new WarRecord();
        rec.world = w.world;
        rec.regionLabel = lbl;
        rec.startedAt = w.startAt;
        rec.endedAt = now;
        rec.attacker = w.attacker;
        rec.attackerGuild = w.attackerGuild;
        Guild ag = w.attackerGuild == null ? null : pl.guilds.get(w.attackerGuild);
        if (ag != null) rec.attackerGuildName = ag.name;
        if (r != null) {
            List<String> names = new ArrayList<>();
            for (UUID o : r.getOwners()) if (names.size() < 3) names.add(pl.name(o));
            rec.defenderOwners = String.join(", ", names);
            if (!r.getOwners().isEmpty()) {
                Guild dg = pl.guilds.guildOf(r.getOwners().get(0));
                if (dg != null) {
                    rec.defenderGuild = dg.id;
                    rec.defenderGuildName = dg.name;
                }
            }
        }
        rec.attackerSide.addAll(att);
        rec.defenderSide.addAll(def);
        rec.attackerKills = w.attackerKills;
        rec.defenderKills = w.defenderKills;
        rec.attackerBlocks = w.attackerBlocks;
        rec.attackerScore = as;
        rec.defenderScore = ds;
        rec.outcome = oc;
        rec.shieldHours = hours;
        pl.data.addHistory(rec, cfg().getInt("war.history-max", 200));

        all().remove(w.id);
        pl.data.save();

        String key = oc == WarRecord.Outcome.ATTACKER_WIN ? "war-result-attacker-win"
                : oc == WarRecord.Outcome.DEFENDER_WIN ? "war-result-defender-win" : "war-result-admin";
        if (cfg().getBoolean("war.broadcast", true)) {
            Bukkit.broadcastMessage(pl.msg("prefix") + pl.msg(key, "region", lbl, "as", score(as), "ds", score(ds)));
        } else {
            tell(all, key, "region", lbl, "as", score(as), "ds", score(ds));
        }
        if (hours > 0) tell(all, "war-shield-started", "region", lbl, "hours", hours);
    }

    private void restore(War w) {
        ProtectedRegion pr = wgRegion(w);
        if (pr == null) return;
        for (StateFlag f : FLAGS) {
            String v = w.savedFlags.get(f.getName());
            if (v == null) continue;
            pr.setFlag(f, v.equals("NONE") ? null : StateFlag.State.valueOf(v));
        }
    }

    /** เรียกเมื่อ PS region ถูกลบ (unclaim/ทำลายธง) */
    public void onTerritoryRemoved(String world, String regionId) {
        War w = warFor(world, regionId);
        if (w != null) {
            if (w.state == War.State.PENDING) pl.pay(Bukkit.getOfflinePlayer(w.attacker), w.fee);
            if (w.bar != null) {
                w.bar.removeAll();
                w.bar = null;
            }
            all().remove(w.id);
        }
        pl.data.territories.remove(DataStore.key(world, regionId));
        pl.data.save();
    }

    // ---------- boss bar ----------
    private void makeBar(War w) {
        if (!cfg().getBoolean("war.bossbar", true)) return;
        if (w.bar != null) w.bar.removeAll();
        w.bar = Bukkit.createBossBar("", BarColor.RED, BarStyle.SEGMENTED_10);
        refreshBar(w, System.currentTimeMillis());
    }

    private void refreshBar(War w, long now) {
        if (w.bar == null) return;
        long total = Math.max(1, w.endAt - w.startAt);
        double prog = Math.max(0, Math.min(1, (w.endAt - now) / (double) total));
        w.bar.setProgress(prog);
        w.bar.setTitle(pl.msg("bar-title", "region", label(w), "time", JasmineSiege.fmt(w.endAt - now)));
        for (UUID u : participants(w)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && !w.bar.getPlayers().contains(p)) w.bar.addPlayer(p);
        }
    }
}
