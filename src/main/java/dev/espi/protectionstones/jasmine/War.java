package dev.espi.protectionstones.jasmine;

import org.bukkit.boss.BossBar;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class War {
    public enum State { PENDING, SCHEDULED, ACTIVE }

    public final UUID id;
    public final String world;
    public final String regionId;
    public final UUID attacker;
    public final Set<UUID> allies = new HashSet<>();
    public UUID attackerGuild; // กิลด์ฝ่ายโจมตี (ถ้ามี)
    public State state = State.PENDING;
    public long createdAt, acceptDeadline, startAt, endAt;
    public double fee;
    public int coreX, coreY, coreZ;
    // คะแนนสงคราม (นับเฉพาะช่วง ACTIVE)
    public int attackerKills, defenderKills, attackerBlocks;
    public final Map<String, String> savedFlags = new HashMap<>();

    // runtime only
    public transient BossBar bar;
    public transient boolean delayNotified;

    public War(UUID id, String world, String regionId, UUID attacker) {
        this.id = id;
        this.world = world;
        this.regionId = regionId;
        this.attacker = attacker;
    }

    public boolean isAttackerSide(UUID u) {
        return attacker.equals(u) || allies.contains(u);
    }
}
