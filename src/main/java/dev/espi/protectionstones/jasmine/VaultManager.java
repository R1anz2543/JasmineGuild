package dev.espi.protectionstones.jasmine;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

/**
 * โหลด/บันทึกคลังกิลด์ — ไฟล์ละกิลด์ที่ plugins/ProtectionStones/jasminesiege-vault/<guildId>.yml
 * บันทึกทันทีทุกครั้งที่มีการฝาก/เบิก (เขียนไฟล์ชั่วคราวแล้วค่อยสลับ ป้องกันไฟล์เสียถ้าเซิร์ฟเวอร์ดับกลางคัน)
 */
public class VaultManager {
    public static final int PAGE = 45;

    private final JasmineSiege pl;
    private final File dir;
    private final Map<UUID, GuildVault> cache = new HashMap<>();

    public VaultManager(JasmineSiege pl) {
        this.pl = pl;
        this.dir = new File(pl.getDataFolder(), "jasminesiege-vault");
    }

    private File file(UUID gid) { return new File(dir, gid + ".yml"); }

    public GuildVault get(UUID gid) {
        return cache.computeIfAbsent(gid, this::load);
    }

    /** ความจุ (จำนวนช่อง) = (หน้าเริ่มต้น + เลเวลทรี "คลัง") × 45 */
    public int capacity(Guild g) {
        int pages = Math.max(1, pl.getConfig().getInt("guild.vault.base-pages", 1)) + g.treeLevel("vault");
        return pages * PAGE;
    }

    public boolean hasItems(UUID gid) {
        return get(gid).used() > 0;
    }

    public void delete(UUID gid) {
        cache.remove(gid);
        File f = file(gid);
        if (f.exists() && !f.delete()) pl.getLogger().warning("ลบไฟล์คลังไม่สำเร็จ: " + f.getName());
    }

    public void record(UUID gid, VaultLogEntry e) {
        GuildVault v = get(gid);
        v.addLog(e, pl.getConfig().getInt("guild.vault.log-max", 500));
        save(v);
    }

    // ---------- load ----------
    private GuildVault load(UUID gid) {
        GuildVault v = new GuildVault(gid);
        File f = file(gid);
        if (!f.exists()) return v;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);

        ConfigurationSection sec = y.getConfigurationSection("items");
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                String raw = sec.getString(k, "");
                try {
                    ItemStack it = ItemStack.deserializeBytes(Base64.getDecoder().decode(raw));
                    v.items.put(Integer.parseInt(k), it);
                } catch (Exception ex) {
                    v.unreadable.put(k, raw); // เก็บดิบไว้ ไม่ทิ้ง
                    pl.getLogger().warning("อ่านไอเทมในคลังไม่ได้ (กิลด์ " + gid + " ช่อง " + k + "): " + ex.getMessage());
                }
            }
        }
        for (Map<?, ?> m : y.getMapList("log")) {
            try {
                VaultLogEntry e = new VaultLogEntry();
                e.time = Long.parseLong(String.valueOf(m.get("t")));
                String pu = String.valueOf(m.get("p"));
                e.player = pu.isEmpty() || pu.equals("null") ? null : UUID.fromString(pu);
                e.playerName = String.valueOf(m.get("n"));
                e.type = VaultLogEntry.Type.valueOf(String.valueOf(m.get("ty")));
                e.material = String.valueOf(m.get("mat")).replace("null", "");
                e.itemName = String.valueOf(m.get("in")).replace("null", "");
                e.amount = Integer.parseInt(String.valueOf(m.get("amt")));
                e.money = Double.parseDouble(String.valueOf(m.get("money")));
                e.note = String.valueOf(m.get("note")).replace("null", "");
                v.log.add(e);
            } catch (Exception ignored) { }
        }
        return v;
    }

    // ---------- save (atomic) ----------
    public void save(GuildVault v) {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<Integer, ItemStack> e : v.items.entrySet()) {
            y.set("items." + e.getKey(), Base64.getEncoder().encodeToString(e.getValue().serializeAsBytes()));
        }
        for (Map.Entry<String, String> e : v.unreadable.entrySet()) y.set("items." + e.getKey(), e.getValue());

        List<Map<String, Object>> list = new ArrayList<>();
        for (VaultLogEntry e : v.log) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("t", e.time);
            m.put("p", e.player == null ? "" : e.player.toString());
            m.put("n", e.playerName);
            m.put("ty", e.type.name());
            m.put("mat", e.material);
            m.put("in", e.itemName);
            m.put("amt", e.amount);
            m.put("money", e.money);
            m.put("note", e.note);
            list.add(m);
        }
        y.set("log", list);

        try {
            dir.mkdirs();
            File tmp = new File(dir, v.guildId + ".yml.tmp");
            y.save(tmp);
            try {
                Files.move(tmp.toPath(), file(v.guildId).toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp.toPath(), file(v.guildId).toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            pl.getLogger().severe("บันทึกคลังกิลด์ไม่สำเร็จ (" + v.guildId + "): " + ex.getMessage());
        }
    }
}
