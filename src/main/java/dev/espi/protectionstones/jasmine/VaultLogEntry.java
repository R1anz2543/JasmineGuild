package dev.espi.protectionstones.jasmine;

import java.util.UUID;

/** บันทึกการเคลื่อนไหวของคลังกิลด์ (ฝาก/เบิกของ, บริจาค, ซื้อของร้านค้า, อัปเกรดทรี) */
public class VaultLogEntry {
    public enum Type { DEPOSIT, WITHDRAW, DONATE, SHOP, UPGRADE }

    public long time;
    public UUID player;
    public String playerName = "";
    public Type type = Type.DEPOSIT;
    public String material = "";
    public String itemName = "";
    public int amount;
    public double money;
    public String note = "";

    public boolean isItemMove() {
        return type == Type.DEPOSIT || type == Type.WITHDRAW;
    }
}
