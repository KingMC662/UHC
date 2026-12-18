package me.tbrk.uhc;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.StringJoiner;
import java.util.UUID;

public final class TeamCommand implements CommandExecutor {

    private final TBRKUHC plugin;

    public TeamCommand(TBRKUHC plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            plugin.err(sender, "Hanya untuk pemain.");
            return true;
        }
        Game g = plugin.game();
        TeamManager tm = plugin.teams();

        if (!g.isTeamMode()) {
            plugin.err(sender, "Mode saat ini solo, command tim tidak aktif.");
            return true;
        }
        if (args.length == 0) {
            plugin.err(sender, "Pakai: /team <create|invite|accept|deny|leave|list>");
            return true;
        }

        String sub = args[0].toLowerCase();
        boolean changes = !sub.equals("list");
        if (changes && g.getPhase() != Game.Phase.LOBBY) {
            plugin.err(sender, "Tim tidak bisa diubah setelah game dimulai.");
            return true;
        }
        if (changes && !g.isParticipant(p.getUniqueId())) {
            plugin.err(sender, "Kamu harus /uhc join dulu.");
            return true;
        }

        switch (sub) {
            case "create" -> {
                if (tm.get(p.getUniqueId()) != null) {
                    plugin.err(sender, "Kamu sudah punya tim.");
                } else {
                    TeamManager.UTeam t = tm.create(p.getUniqueId());
                    plugin.ok(sender, "Tim #" + t.id + " dibuat. Undang teman dengan /team invite <pemain>.");
                }
            }
            case "invite" -> {
                if (args.length < 2) { plugin.err(sender, "Pakai: /team invite <pemain>"); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { plugin.err(sender, "Pemain tidak ditemukan."); return true; }
                String r = tm.invite(p, target);
                if (r != null) plugin.err(sender, r);
                else plugin.ok(sender, "Invite dikirim ke " + target.getName() + ".");
            }
            case "accept" -> {
                String r = tm.accept(p);
                if (r != null) plugin.err(sender, r); else plugin.ok(sender, "Kamu bergabung ke tim.");
            }
            case "deny" -> {
                String r = tm.deny(p);
                if (r != null) plugin.err(sender, r); else plugin.ok(sender, "Invite ditolak.");
            }
            case "leave" -> {
                String r = tm.leave(p.getUniqueId());
                if (r != null) plugin.err(sender, r); else plugin.ok(sender, "Kamu keluar dari tim.");
            }
            case "list" -> {
                TeamManager.UTeam t = tm.get(p.getUniqueId());
                if (t == null) { plugin.err(sender, "Kamu tidak punya tim."); return true; }
                StringJoiner sj = new StringJoiner(", ");
                for (UUID u : t.members) {
                    Player m = Bukkit.getPlayer(u);
                    String n = TBRKUHC.esc(m != null ? m.getName() : g.name(u));
                    sj.add(u.equals(t.leader) ? "<gold>" + n + "<white>" : n);
                }
                sender.sendMessage(plugin.prefixed("<yellow>Tim #" + t.id + ": <white>" + sj));
            }
            default -> plugin.err(sender, "Pakai: /team <create|invite|accept|deny|leave|list>");
        }
        return true;
    }
}
