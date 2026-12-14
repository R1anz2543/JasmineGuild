package dev.espi.protectionstones.jasmine;

import dev.espi.protectionstones.PSRegion;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * /siege เปิดเมนู GUI สงคราม (สถานะ / คำขอ / ประวัติ / โล่)
 * คำสั่งที่เหลือ: ally, buyraid, (accept|decline ใช้กับปุ่มคลิกในแชต)
 * คำสั่งแอดมิน (OP หรือ jasminesiege.admin เท่านั้น): give, end, reload
 */
public class SiegeCommand implements CommandExecutor, TabCompleter {
    private final JasmineSiege pl;

    public SiegeCommand(JasmineSiege pl) {
        this.pl = pl;
    }

    private static boolean isAdmin(CommandSender s) {
        return s.isOp() || s.hasPermission("jasminesiege.admin");
    }

    private Player player(CommandSender s) {
        if (s instanceof Player p) return p;
        pl.send(s, "only-player");
        return null;
    }

    private void help(CommandSender sender) {
        for (String l : pl.getConfig().getStringList("help-lines")) {
            sender.sendMessage(ChatColor.translateAlternateColorCodes('&', l));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            Player p = player(sender);
            if (p != null) pl.warGui.openMain(p, null);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "menu" -> {
                Player p = player(sender);
                if (p != null) pl.warGui.openMain(p, null);
            }
            case "accept", "decline" -> { // ใช้กับปุ่มคลิกในแชต
                Player p = player(sender);
                if (p == null) return true;
                String who = args.length > 1 ? args[1] : null;
                List<War> list = pl.wars.pendingFor(p.getUniqueId(), who);
                if (list.isEmpty()) {
                    pl.send(p, "err-no-request");
                    return true;
                }
                if (list.size() > 1 && who == null) {
                    pl.warGui.openMain(p, null);
                    pl.send(p, "err-multiple");
                    return true;
                }
                War w = list.get(0);
                String err = args[0].equalsIgnoreCase("accept") ? pl.wars.accept(p, w) : pl.wars.decline(p, w);
                if (err != null) pl.send(p, err);
            }
            case "ally" -> {
                Player p = player(sender);
                if (p == null) return true;
                Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (target == null) {
                    pl.send(p, "err-player");
                    return true;
                }
                War w = pl.wars.attackerWar(p.getUniqueId());
                if (w == null) {
                    pl.send(p, "err-no-war");
                    return true;
                }
                String err = pl.wars.addAlly(w, target);
                if (err != null) pl.send(p, err);
                else pl.send(p, "ally-added", "player", target.getName());
            }
            case "buyraid" -> {
                Player p = player(sender);
                if (p == null) return true;
                String err = pl.buyRaid(p);
                if (err != null) pl.send(p, err);
            }
            case "give" -> {
                if (!isAdmin(sender)) {
                    pl.send(sender, "no-perm");
                    return true;
                }
                Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1])
                        : (sender instanceof Player sp ? sp : null);
                if (target == null) {
                    pl.send(sender, "err-player");
                    return true;
                }
                pl.giveRaid(target);
                pl.send(target, "raid-given");
            }
            case "end" -> {
                // ผู้เล่นทั่วไปใช้ไม่ได้ — เฉพาะ OP / แอดมิน
                if (!isAdmin(sender)) {
                    pl.send(sender, "no-perm");
                    return true;
                }
                War w = null;
                if (args.length > 1) {
                    w = pl.wars.findByRegion(args[1]);
                } else if (sender instanceof Player p) {
                    PSRegion r = PSRegion.fromLocation(p.getLocation());
                    if (r != null) w = pl.wars.warFor(r.getWorld().getName(), r.getId());
                } else {
                    pl.send(sender, "end-usage");
                    return true;
                }
                if (w == null) {
                    pl.send(sender, "info-none");
                    return true;
                }
                if (w.state == War.State.ACTIVE) pl.wars.end(w, true);
                else pl.wars.cancelWar(w);
                pl.send(sender, "end-ok");
            }
            case "reload" -> {
                if (!isAdmin(sender)) {
                    pl.send(sender, "no-perm");
                    return true;
                }
                pl.reloadConfig();
                pl.send(sender, "reload-ok");
            }
            default -> help(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("menu", "ally", "buyraid", "help"));
            if (isAdmin(sender)) subs.addAll(List.of("give", "end", "reload"));
            for (String s : subs) if (s.startsWith(args[0].toLowerCase())) out.add(s);
        } else if (args.length == 2) {
            String a0 = args[0].toLowerCase();
            if (a0.equals("ally") || (a0.equals("give") && isAdmin(sender))) {
                for (Player p : Bukkit.getOnlinePlayers())
                    if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
            }
        }
        return out;
    }
}
