package me.tbrk.uhc;

import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public final class UHCCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = List.of(
            "join", "leave", "status", "help", "team",
            "start", "stop", "reload", "admin", "settime", "border", "mode", "setlobby");
    private static final Set<String> PUBLIC = Set.of("join", "leave", "status", "help", "team");

    private final TBRKUHC plugin;
    private final TeamCommand teamCmd;

    public UHCCommand(TBRKUHC plugin) {
        this.plugin = plugin;
        this.teamCmd = new TeamCommand(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            help(sender);
            return true;
        }
        String sub = args[0].toLowerCase();
        if (!PUBLIC.contains(sub) && !sender.hasPermission("uhc.admin")) {
            plugin.err(sender, "Kamu tidak punya izin.");
            return true;
        }
        Game g = plugin.game();

        switch (sub) {
            case "join" -> {
                if (!(sender instanceof Player p)) { plugin.err(sender, "Hanya untuk pemain."); return true; }
                String r = g.join(p);
                if (r != null) plugin.err(sender, r);
                else plugin.broadcast("<green>" + TBRKUHC.esc(p.getName()) + " <gray>bergabung. ("
                        + g.participants().size() + " pemain)");
            }
            case "leave" -> {
                if (!(sender instanceof Player p)) { plugin.err(sender, "Hanya untuk pemain."); return true; }
                String r = g.leave(p);
                if (r != null) plugin.err(sender, r); else plugin.ok(sender, "Kamu keluar dari UHC.");
            }
            case "status" -> status(sender);
            case "team" -> teamCmd.onCommand(sender, cmd, label, Arrays.copyOfRange(args, 1, args.length));
            case "start" -> {
                String r = g.start();
                if (r != null) plugin.err(sender, r);
            }
            case "stop" -> {
                String r = g.stop();
                if (r != null) plugin.err(sender, r);
            }
            case "reload" -> {
                plugin.reloadAll();
                plugin.ok(sender, "Config dimuat ulang. Fase yang belum dimulai memakai nilai baru.");
            }
            case "admin" -> {
                if (!(sender instanceof Player p)) { plugin.err(sender, "Hanya untuk pemain."); return true; }
                String r = g.toggleAdmin(p);
                if (r != null) plugin.err(sender, r);
            }
            case "setlobby" -> {
                if (!(sender instanceof Player p)) { plugin.err(sender, "Hanya untuk pemain."); return true; }
                g.setLobby(p.getLocation());
                plugin.ok(sender, "Lobby diatur di posisimu.");
            }
            case "mode" -> {
                if (args.length < 2 || !(args[1].equalsIgnoreCase("solo") || args[1].equalsIgnoreCase("team"))) {
                    plugin.err(sender, "Pakai: /uhc mode <solo|team>");
                    return true;
                }
                if (g.getPhase() != Game.Phase.LOBBY) { plugin.err(sender, "Hanya bisa saat lobby."); return true; }
                plugin.getConfig().set("mode", args[1].toLowerCase());
                plugin.saveConfig();
                if (args[1].equalsIgnoreCase("solo")) plugin.teams().clear();
                plugin.ok(sender, "Mode: " + args[1].toLowerCase());
            }
            case "settime" -> {
                if (args.length < 3) { plugin.err(sender, "Pakai: /uhc settime <grace|border|shrink|deathmatch> <menit>"); return true; }
                String key = switch (args[1].toLowerCase()) {
                    case "grace" -> "times.grace";
                    case "border" -> "times.border-start";
                    case "shrink" -> "times.border-duration";
                    case "deathmatch" -> "times.deathmatch";
                    default -> null;
                };
                Integer v = parseInt(args[2]);
                if (key == null || v == null || v < 1) {
                    plugin.err(sender, "Pakai: /uhc settime <grace|border|shrink|deathmatch> <menit>");
                    return true;
                }
                plugin.getConfig().set(key, v);
                plugin.saveConfig();
                plugin.ok(sender, args[1].toLowerCase() + " = " + v + " menit (berlaku untuk fase yang belum dimulai).");
            }
            case "border" -> {
                if (args.length < 3) { plugin.err(sender, "Pakai: /uhc border <start|final|set> <ukuran>"); return true; }
                Double v = parseDouble(args[2]);
                if (v == null || v < 1) { plugin.err(sender, "Ukuran tidak valid."); return true; }
                switch (args[1].toLowerCase()) {
                    case "start" -> {
                        plugin.getConfig().set("border.start-size", v);
                        plugin.saveConfig();
                        plugin.ok(sender, "Ukuran awal border: " + v.intValue());
                    }
                    case "final" -> {
                        plugin.getConfig().set("border.final-size", v);
                        plugin.saveConfig();
                        plugin.ok(sender, "Ukuran akhir border: " + v.intValue());
                    }
                    case "set" -> {
                        World w = g.gameWorld();
                        if (w == null) { plugin.err(sender, "World game tidak ditemukan."); return true; }
                        w.getWorldBorder().setSize(v);
                        plugin.ok(sender, "Border diubah langsung ke " + v.intValue());
                    }
                    default -> plugin.err(sender, "Pakai: /uhc border <start|final|set> <ukuran>");
                }
            }
            default -> help(sender);
        }
        return true;
    }

    private void status(CommandSender s) {
        Game g = plugin.game();
        World w = g.gameWorld();
        s.sendMessage(plugin.prefixed("<red><bold>Status UHC"));
        s.sendMessage(TBRKUHC.mm("<gray>Fase: <white>" + g.phaseName()));
        s.sendMessage(TBRKUHC.mm("<gray>Mode: <white>" + (g.isTeamMode() ? "Team" : "Solo")));
        s.sendMessage(TBRKUHC.mm("<gray>Pemain: <white>" + g.participants().size()
                + " <gray>| Hidup: <white>" + g.aliveCount()));
        if (g.getPhase() != Game.Phase.LOBBY) {
            s.sendMessage(TBRKUHC.mm("<gray>Timer: <white>" + Game.fmt(g.getElapsed())
                    + " <gray>| " + g.nextInfo()));
        }
        if (w != null) {
            s.sendMessage(TBRKUHC.mm("<gray>Border: <white>±" + (int) (w.getWorldBorder().getSize() / 2)
                    + " <gray>(akhir: <white>±"
                    + (int) (plugin.getConfig().getDouble("border.final-size", 100) / 2) + "<gray>)"));
        }
    }

    private void help(CommandSender s) {
        s.sendMessage(plugin.prefixed("<red><bold>Bantuan"));
        s.sendMessage(TBRKUHC.mm("<yellow>/uhc join|leave|status"));
        s.sendMessage(TBRKUHC.mm("<yellow>/team create|invite|accept|deny|leave|list"));
        if (s.hasPermission("uhc.admin")) {
            s.sendMessage(TBRKUHC.mm("<gold>/uhc start|stop|reload|admin|setlobby"));
            s.sendMessage(TBRKUHC.mm("<gold>/uhc settime <grace|border|shrink|deathmatch> <menit>"));
            s.sendMessage(TBRKUHC.mm("<gold>/uhc border <start|final|set> <ukuran>"));
            s.sendMessage(TBRKUHC.mm("<gold>/uhc mode <solo|team>"));
        }
    }

    private static Integer parseInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return null; }
    }

    private static Double parseDouble(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return null; }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : SUBS) {
                if (!PUBLIC.contains(s) && !sender.hasPermission("uhc.admin")) continue;
                if (s.startsWith(args[0].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2) {
            List<String> opts = switch (args[0].toLowerCase()) {
                case "settime" -> List.of("grace", "border", "shrink", "deathmatch");
                case "border" -> List.of("start", "final", "set");
                case "mode" -> List.of("solo", "team");
                case "team" -> List.of("create", "invite", "accept", "deny", "leave", "list");
                default -> List.of();
            };
            for (String s : opts) if (s.startsWith(args[1].toLowerCase())) out.add(s);
        }
        return out;
    }
}
