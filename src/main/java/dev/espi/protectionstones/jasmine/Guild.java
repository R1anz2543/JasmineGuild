package dev.espi.protectionstones.jasmine;

import org.bukkit.ChatColor;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class Guild {
    public enum Role {
        LEADER(3), OFFICER(2), MEMBER(1);
        public final int rank;
        Role(int rank) { this.rank = rank; }
    }

    public final UUID id;
    public String name;
    public String tag;
    public ChatColor color = ChatColor.AQUA;
    public boolean friendlyFire;
    public long createdAt;
    public final Map<UUID, Role> members = new LinkedHashMap<>();

    // เงินกองกลาง / กิลด์ทรี / ยอดบริจาครายคน
    public double bank;
    public final Map<String, Integer> tree = new HashMap<>();
    public final Map<UUID, Double> donated = new HashMap<>();

    // ธงอาณาเขตของกิลด์ (จำกัด 1 ชิ้นต่อกิลด์): region ที่ปักแล้ว หรือ ไอเทมที่ซื้อ/ได้มาแต่ยังไม่ปัก
    public String flagWorld, flagRegion;
    public boolean flagIssued;

    public int treeLevel(String id) { return tree.getOrDefault(id, 0); }

    public Guild(UUID id, String name, String tag) {
        this.id = id;
        this.name = name;
        this.tag = tag;
    }

    public Role roleOf(UUID u) { return members.get(u); }

    public UUID leader() {
        for (Map.Entry<UUID, Role> e : members.entrySet()) if (e.getValue() == Role.LEADER) return e.getKey();
        return null;
    }

    /** ชื่อ vanilla team บน main scoreboard */
    public String teamName() { return "js_" + id.toString().substring(0, 8); }
}
