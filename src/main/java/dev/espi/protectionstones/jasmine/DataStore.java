package dev.espi.protectionstones.jasmine;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class DataStore {
    public static class TData {
        public String world, region;
        public int level;
        public long shieldUntil;
    }

    private final JasmineSiege pl;
    private final File file;
    public final Map<String, TData> territories = new HashMap<>();
    public final Map<UUID, War> wars = new LinkedHashMap<>();
    public final List<WarRecord> history = new ArrayList<>(); // เก่า -> ใหม่
    public boolean dirty;

    /** สต็อกรายสัปดาห์ของร้านค้ากิลด์: scope (g:<guildId> หรือ global) -> (itemId -> จำนวนชุดที่ซื้อแล้ว) */
    public long shopWeekStart;
    public final Map<String, Map<String, Integer>> shopBought = new HashMap<>();

    public void markDirty() { dirty = true; }

    public void addHistory(WarRecord r, int max) {
        history.add(r);
        while (history.size() > Math.max(1, max)) history.remove(0);
    }

    public DataStore(JasmineSiege pl) {
        this.pl = pl;
        this.file = new File(pl.getDataFolder(), "jasminesiege-data.yml");
    }

    public static String key(String world, String region) {
        return world + "|" + region;
    }

    public TData territory(String world, String region) {
        return territories.computeIfAbsent(key(world, region), k -> {
            TData t = new TData();
            t.world = world;
            t.region = region;
            return t;
        });
    }

    private static long lng(Object o) {
        if (o instanceof Number n) return n.longValue();
        if (o == null) return 0;
        try { return Long.parseLong(String.valueOf(o)); } catch (Exception e) { return 0; }
    }

    private static double dbl(Object o) {
        if (o instanceof Number n) return n.doubleValue();
        if (o == null) return 0;
        try { return Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return 0; }
    }

    public void load() {
        territories.clear();
        wars.clear();
        history.clear();
        shopBought.clear();
        shopWeekStart = 0;
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);

        shopWeekStart = y.getLong("shopweek", 0);
        for (Map<?, ?> m : y.getMapList("shopstock")) {
            try {
                String scope = String.valueOf(m.get("scope"));
                String item = String.valueOf(m.get("item"));
                shopBought.computeIfAbsent(scope, k -> new HashMap<>()).put(item, (int) lng(m.get("count")));
            } catch (Exception ignored) { }
        }

        for (Map<?, ?> m : y.getMapList("history")) {
            try {
                WarRecord r = new WarRecord();
                r.world = String.valueOf(m.get("world"));
                r.regionLabel = String.valueOf(m.get("label"));
                r.startedAt = lng(m.get("start"));
                r.endedAt = lng(m.get("end"));
                r.attacker = UUID.fromString(String.valueOf(m.get("attacker")));
                String ag = String.valueOf(m.get("aguild"));
                if (!ag.isEmpty() && !ag.equals("null")) r.attackerGuild = UUID.fromString(ag);
                String dg = String.valueOf(m.get("dguild"));
                if (!dg.isEmpty() && !dg.equals("null")) r.defenderGuild = UUID.fromString(dg);
                r.attackerGuildName = String.valueOf(m.get("aguildname")).replace("null", "");
                r.defenderGuildName = String.valueOf(m.get("dguildname")).replace("null", "");
                r.defenderOwners = String.valueOf(m.get("owners")).replace("null", "");
                Object as = m.get("aside");
                if (as instanceof List<?> l) for (Object o : l) r.attackerSide.add(UUID.fromString(String.valueOf(o)));
                Object ds = m.get("dside");
                if (ds instanceof List<?> l) for (Object o : l) r.defenderSide.add(UUID.fromString(String.valueOf(o)));
                r.attackerKills = (int) lng(m.get("ak"));
                r.defenderKills = (int) lng(m.get("dk"));
                r.attackerBlocks = (int) lng(m.get("ab"));
                r.attackerScore = dbl(m.get("ascore"));
                r.defenderScore = dbl(m.get("dscore"));
                r.outcome = WarRecord.Outcome.valueOf(String.valueOf(m.get("outcome")));
                r.shieldHours = lng(m.get("shield"));
                history.add(r);
            } catch (Exception ex) {
                pl.getLogger().warning("ข้ามประวัติสงครามที่เสียหาย: " + ex.getMessage());
            }
        }

        for (Map<?, ?> m : y.getMapList("territories")) {
            TData t = new TData();
            t.world = String.valueOf(m.get("world"));
            t.region = String.valueOf(m.get("region"));
            t.level = (int) lng(m.get("level"));
            t.shieldUntil = lng(m.get("shield"));
            territories.put(key(t.world, t.region), t);
        }

        for (Map<?, ?> m : y.getMapList("wars")) {
            try {
                War w = new War(UUID.fromString(String.valueOf(m.get("id"))),
                        String.valueOf(m.get("world")), String.valueOf(m.get("region")),
                        UUID.fromString(String.valueOf(m.get("attacker"))));
                w.state = War.State.valueOf(String.valueOf(m.get("state")));
                w.createdAt = lng(m.get("created"));
                w.acceptDeadline = lng(m.get("deadline"));
                w.startAt = lng(m.get("start"));
                w.endAt = lng(m.get("end"));
                w.fee = dbl(m.get("fee"));
                String ag = String.valueOf(m.get("aguild"));
                if (!ag.isEmpty() && !ag.equals("null")) w.attackerGuild = UUID.fromString(ag);
                w.coreX = (int) lng(m.get("cx"));
                w.coreY = (int) lng(m.get("cy"));
                w.coreZ = (int) lng(m.get("cz"));
                w.attackerKills = (int) lng(m.get("ak"));
                w.defenderKills = (int) lng(m.get("dk"));
                w.attackerBlocks = (int) lng(m.get("ab"));
                Object al = m.get("allies");
                if (al instanceof List<?> l) for (Object o : l) w.allies.add(UUID.fromString(String.valueOf(o)));
                Object fl = m.get("flags");
                if (fl instanceof Map<?, ?> fm)
                    for (Map.Entry<?, ?> e : fm.entrySet())
                        w.savedFlags.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                wars.put(w.id, w);
            } catch (Exception ex) {
                pl.getLogger().warning("ข้ามข้อมูลสงครามที่เสียหาย: " + ex.getMessage());
            }
        }
    }

    public void save() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();

        List<Map<String, Object>> tl = new ArrayList<>();
        for (TData t : territories.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", t.world);
            m.put("region", t.region);
            m.put("level", t.level);
            m.put("shield", t.shieldUntil);
            tl.add(m);
        }
        y.set("territories", tl);

        List<Map<String, Object>> wl = new ArrayList<>();
        for (War w : wars.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", w.id.toString());
            m.put("world", w.world);
            m.put("region", w.regionId);
            m.put("attacker", w.attacker.toString());
            m.put("state", w.state.name());
            m.put("created", w.createdAt);
            m.put("deadline", w.acceptDeadline);
            m.put("start", w.startAt);
            m.put("end", w.endAt);
            m.put("fee", w.fee);
            m.put("aguild", w.attackerGuild == null ? "" : w.attackerGuild.toString());
            m.put("cx", w.coreX);
            m.put("cy", w.coreY);
            m.put("cz", w.coreZ);
            m.put("ak", w.attackerKills);
            m.put("dk", w.defenderKills);
            m.put("ab", w.attackerBlocks);
            List<String> al = new ArrayList<>();
            for (UUID u : w.allies) al.add(u.toString());
            m.put("allies", al);
            m.put("flags", new LinkedHashMap<>(w.savedFlags));
            wl.add(m);
        }
        y.set("wars", wl);

        List<Map<String, Object>> hl = new ArrayList<>();
        for (WarRecord r : history) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", r.world);
            m.put("label", r.regionLabel);
            m.put("start", r.startedAt);
            m.put("end", r.endedAt);
            m.put("attacker", r.attacker == null ? "" : r.attacker.toString());
            m.put("aguild", r.attackerGuild == null ? "" : r.attackerGuild.toString());
            m.put("dguild", r.defenderGuild == null ? "" : r.defenderGuild.toString());
            m.put("aguildname", r.attackerGuildName);
            m.put("dguildname", r.defenderGuildName);
            m.put("owners", r.defenderOwners);
            List<String> a = new ArrayList<>();
            for (UUID u : r.attackerSide) a.add(u.toString());
            List<String> d = new ArrayList<>();
            for (UUID u : r.defenderSide) d.add(u.toString());
            m.put("aside", a);
            m.put("dside", d);
            m.put("ak", r.attackerKills);
            m.put("dk", r.defenderKills);
            m.put("ab", r.attackerBlocks);
            m.put("ascore", r.attackerScore);
            m.put("dscore", r.defenderScore);
            m.put("outcome", r.outcome.name());
            m.put("shield", r.shieldHours);
            hl.add(m);
        }
        y.set("history", hl);

        y.set("shopweek", shopWeekStart);
        List<Map<String, Object>> sl = new ArrayList<>();
        for (Map.Entry<String, Map<String, Integer>> sc : shopBought.entrySet()) {
            for (Map.Entry<String, Integer> it : sc.getValue().entrySet()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("scope", sc.getKey());
                m.put("item", it.getKey());
                m.put("count", it.getValue());
                sl.add(m);
            }
        }
        y.set("shopstock", sl);

        try {
            pl.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            pl.getLogger().severe("บันทึกไฟล์ไม่สำเร็จ: " + e.getMessage());
        }
    }
}
