package dev.espi.protectionstones.jasmine;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** บันทึกผลสงครามหนึ่งครั้ง (สำหรับเมนูประวัติแพ้-ชนะ) */
public class WarRecord {
    public enum Outcome { ATTACKER_WIN, DEFENDER_WIN, ADMIN_END }

    public String world = "";
    public String regionLabel = "";
    public long startedAt, endedAt;
    public UUID attacker;
    public UUID attackerGuild, defenderGuild;
    public String attackerGuildName = "", defenderGuildName = "", defenderOwners = "";
    public final Set<UUID> attackerSide = new HashSet<>();
    public final Set<UUID> defenderSide = new HashSet<>();
    public int attackerKills, defenderKills, attackerBlocks;
    public double attackerScore, defenderScore;
    public Outcome outcome = Outcome.DEFENDER_WIN;
    public long shieldHours;
}
