package dev.espi.protectionstones.jasmine;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class GuildCommand implements CommandExecutor, TabCompleter {
    private final JasmineSiege pl;

    public GuildCommand(JasmineSiege pl) {
        this.pl = pl;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            pl.send(sender, "only-player");
            return true;
        }
        if (args.length == 0) {
            pl.guildGui.openMain(p);
            return true;
        }
        GuildManager gm = pl.guilds;
        switch (args[0].toLowerCase()) {
            case "create" -> {
                if (args.length < 2) {
                    help(p);
                    return true;
                }
                String tag = args.length > 2 ? args[2] : gm.autoTag(args[1]);
                String err = gm.create(p, args[1], tag);
                if (err != null) pl.send(p, err);
                else pl.send(p, "g-created", "name", args[1]);
            }
            case "invite" -> {
                Player t = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (t == null) pl.send(p, "err-player");
                else {
                    String err = gm.invite(p, t);
                    if (err != null) pl.send(p, err);
                }
            }
            case "accept", "decline" -> {
                UUID gid = null;
                List<GuildManager.Invite> inv = gm.invitesFor(p.getUniqueId());
                if (args.length > 1) {
                    Guild g = gm.findByName(args[1]);
                    if (g != null) gid = g.id;
                } else if (inv.size() == 1) {
                    gid = inv.get(0).guild;
                }
                if (gid == null) {
                    pl.send(p, "g-err-no-invite");
                    return true;
                }
                boolean accept = args[0].equalsIgnoreCase("accept");
                String err = accept ? gm.accept(p, gid) : gm.decline(p, gid);
                if (err != null) pl.send(p, err);
                else if (accept) {
                    Guild g = gm.get(gid);
                    pl.send(p, "g-welcome", "guild", g == null ? "" : g.name);
                }
            }
            case "leave" -> {
                String err = gm.leave(p);
                if (err != null) pl.send(p, err);
            }
            case "chat" -> {
                if (gm.guildOf(p.getUniqueId()) == null) {
                    pl.send(p, "g-err-no-guild");
                    return true;
                }
                if (args.length > 1) {
                    gm.sendGuildChat(p, String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)));
                } else {
                    gm.toggleChat(p);
                }
            }
            case "resetflag" -> { // แอดมิน: รีเซ็ตสถานะธงอาณาเขตของกิลด์ (กรณีไอเทมหาย)
                if (!(p.isOp() || p.hasPermission("jasminesiege.admin"))) {
                    pl.send(p, "no-perm");
                    return true;
                }
                Guild g = args.length > 1 ? gm.findByName(args[1]) : gm.guildOf(p.getUniqueId());
                if (g == null) {
                    pl.send(p, "g-err-not-found");
                    return true;
                }
                pl.flags.resetFlag(g);
                pl.send(p, "flag-reset-ok", "guild", g.name);
            }
            case "adoptflag" -> { // แอดมิน: ยืนบนอาณาเขตเดิมที่ปักก่อนอัปเดต แล้วผูกเข้ากับกิลด์ (นับเป็นธง 1 ชิ้นของกิลด์)
                if (!(p.isOp() || p.hasPermission("jasminesiege.admin"))) {
                    pl.send(p, "no-perm");
                    return true;
                }
                Guild g = args.length > 1 ? gm.findByName(args[1]) : null;
                dev.espi.protectionstones.PSRegion r = dev.espi.protectionstones.PSRegion.fromLocation(p.getLocation());
                if (g == null) {
                    pl.send(p, "g-err-not-found");
                } else if (r == null || !pl.territories.isTerritory(r)) {
                    pl.send(p, "err-not-territory");
                } else {
                    String err = pl.flags.adopt(g, r);
                    if (err != null) pl.send(p, err);
                    else pl.send(p, "flag-adopt-ok", "guild", g.name);
                }
            }
            case "vault" -> pl.vaultGui.open(p, 0, null);
            case "bank" -> pl.bankGui.openBank(p, null);
            case "shop" -> pl.bankGui.openShop(p, null);
            case "tree" -> pl.bankGui.openTree(p, null);
            case "donate" -> {
                if (args.length < 2) {
                    pl.bankGui.openBank(p, null);
                    return true;
                }
                double amt;
                try {
                    amt = Double.parseDouble(args[1].replace(",", ""));
                } catch (NumberFormatException ex) {
                    pl.send(p, "bank-err-number");
                    return true;
                }
                String err = pl.guildEco.donate(p, amt);
                if (err != null) pl.send(p, err);
            }
            default -> help(p);
        }
        return true;
    }

    private void help(Player p) {
        for (String l : pl.getConfig().getStringList("guild.help-lines")) {
            p.sendMessage(ChatColor.translateAlternateColorCodes('&', l));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("create", "invite", "accept", "decline", "leave", "chat", "vault", "bank", "shop", "tree", "donate"))
                if (s.startsWith(args[0].toLowerCase())) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("invite")) {
            for (Player p : Bukkit.getOnlinePlayers())
                if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
        }
        return out;
    }
}
