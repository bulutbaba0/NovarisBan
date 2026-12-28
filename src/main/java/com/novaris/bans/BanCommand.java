package com.novaris.bans;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;

public class BanCommand implements CommandExecutor {

    private final NovarisBanPlugin plugin;

    public BanCommand(NovarisBanPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();
        String actor = sender.getName();

        if (!sender.hasPermission("novarisban." + name)) {
            sender.sendMessage(plugin.color(plugin.getPrefix() + plugin.getConfig().getString("messages.no-permission")));
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(plugin.color(plugin.getPrefix() + "&cKullanim: /" + name + " <oyuncu|ip> [sure] [sebep]"));
            return true;
        }

        String target = args[0];

        switch (name) {
            case "ban", "mute" -> {
                PunishmentParsed parsed = parseDurationAndReason(args);
                String type = name.equals("ban") ? "BAN" : "MUTE";
                Player online = Bukkit.getPlayerExact(target);
                String uuid = online != null ? online.getUniqueId().toString() : null;
                String ip = online != null && online.getAddress() != null ? online.getAddress().getAddress().getHostAddress() : null;

                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    plugin.getDb().deactivate(type, target, false);
                    long now = System.currentTimeMillis();
                    long exp = parsed.durationMs > 0 ? now + parsed.durationMs : -1;
                    plugin.getDb().insertPunishment(new Punishment(0, type, uuid, target, ip, actor, parsed.reason, now, exp, true));

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (online != null && type.equals("BAN")) {
                            online.kickPlayer(plugin.color(String.join("\n", plugin.getConfig().getStringList("messages.ban-screen"))
                                    .replace("%reason%", parsed.reason)
                                    .replace("%actor%", actor)
                                    .replace("%duration%", parsed.durationMs > 0 ? formatMs(parsed.durationMs) : "Sinirsiz")));
                        }
                        String key = type.equals("BAN") ? "messages.broadcast-ban" : "messages.broadcast-mute";
                        broadcast(key, actor, target, parsed.reason);
                    });
                });
            }

            case "unban", "unmute" -> {
                String type = name.equals("unban") ? "BAN" : "MUTE";
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    int count = plugin.getDb().deactivate(type, target, false);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (count > 0) {
                            broadcast(type.equals("BAN") ? "messages.broadcast-unban" : "messages.broadcast-unmute", actor, target, "");
                        } else {
                            sender.sendMessage(plugin.color(plugin.getPrefix() + "&eAktif ceza bulunamadi."));
                        }
                    });
                });
            }

            case "banip", "muteip" -> {
                PunishmentParsed parsed = parseDurationAndReason(args);
                String type = name.equals("banip") ? "IP_BAN" : "IP_MUTE";
                Player online = Bukkit.getPlayerExact(target);

                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    String ip = isIp(target) ? target : (online != null && online.getAddress() != null
                            ? online.getAddress().getAddress().getHostAddress()
                            : plugin.getDb().getLastIpByName(target));

                    if (ip == null) {
                        Bukkit.getScheduler().runTask(plugin, () ->
                                sender.sendMessage(plugin.color(plugin.getPrefix() + "&cIP adresi bulunamadi.")));
                        return;
                    }

                    plugin.getDb().deactivate(type, ip, true);
                    long now = System.currentTimeMillis();
                    long exp = parsed.durationMs > 0 ? now + parsed.durationMs : -1;
                    plugin.getDb().insertPunishment(new Punishment(0, type,
                            online != null ? online.getUniqueId().toString() : null,
                            isIp(target) ? null : target,
                            ip, actor, parsed.reason, now, exp, true));

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (type.equals("IP_BAN")) {
                            for (Player p : Bukkit.getOnlinePlayers()) {
                                if (p.getAddress() != null && p.getAddress().getAddress().getHostAddress().equals(ip)) {
                                    p.kickPlayer(plugin.color("&cIP adresiniz yasaklandi: " + parsed.reason));
                                }
                            }
                        }
                        broadcast(type.equals("IP_BAN") ? "messages.broadcast-ban" : "messages.broadcast-mute", actor, target, parsed.reason);
                    });
                });
            }

            case "unbanip", "unmuteip" -> {
                String type = name.equals("unbanip") ? "IP_BAN" : "IP_MUTE";
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    String ip = isIp(target) ? target : plugin.getDb().getLastIpByName(target);
                    if (ip == null) {
                        Bukkit.getScheduler().runTask(plugin, () ->
                                sender.sendMessage(plugin.color(plugin.getPrefix() + "&cIP adresi bulunamadi.")));
                        return;
                    }
                    int count = plugin.getDb().deactivate(type, ip, true);
                    Bukkit.getScheduler().runTask(plugin, () ->
                            sender.sendMessage(plugin.color(plugin.getPrefix() + (count > 0 ? "&aIP cezasi kaldirildi." : "&eAktif IP cezasi yok."))));
                });
            }

            case "dupeip" -> {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    String ip = isIp(target) ? target : plugin.getDb().getLastIpByName(target);
                    if (ip == null) {
                        Bukkit.getScheduler().runTask(plugin, () ->
                                sender.sendMessage(plugin.color(plugin.getPrefix() + "&cKayitli IP bulunamadi.")));
                        return;
                    }
                    List<String> accounts = plugin.getDb().getAccountsByIp(ip);
                    Bukkit.getScheduler().runTask(plugin, () ->
                            sender.sendMessage(plugin.color(plugin.getPrefix() + "&7IP (&f" + ip + "&7) hesaplari: &f" + String.join(", ", accounts))));
                });
            }

            case "checkban", "checkmute" -> {
                boolean isBan = name.equals("checkban");
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    String ip = isIp(target) ? target : plugin.getDb().getLastIpByName(target);
                    Punishment p = plugin.getDb().getActivePunishment(isBan ? "BAN" : "MUTE", null, target, null);
                    if (p == null && ip != null) {
                        p = plugin.getDb().getActivePunishment(isBan ? "IP_BAN" : "IP_MUTE", null, null, ip);
                    }
                    Punishment finalP = p;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (finalP == null) {
                            sender.sendMessage(plugin.color(plugin.getPrefix() + "&aAktif ceza bulunamadi."));
                        } else {
                            sender.sendMessage(plugin.color(plugin.getPrefix() + "&cTur: &f" + finalP.type()
                                    + " &8| &cYetkili: &f" + finalP.actor()
                                    + " &8| &cKalan: &f" + finalP.formatRemaining()
                                    + " &8| &cSebep: &f" + finalP.reason()));
                        }
                    });
                });
            }
        }
        return true;
    }

    private void broadcast(String path, String actor, String target, String reason) {
        String msg = plugin.getConfig().getString(path, "")
                .replace("%actor%", actor)
                .replace("%target%", target)
                .replace("%reason%", reason);
        Bukkit.broadcastMessage(plugin.color(plugin.getPrefix() + msg));
    }

    private boolean isIp(String s) {
        return s.matches("^\\d{1,3}(\\.\\d{1,3}){3}$");
    }

    private String formatMs(long ms) {
        long sec = ms / 1000;
        long d = sec / 86400, h = (sec % 86400) / 3600, m = (sec % 3600) / 60;
        return (d > 0 ? d + "g " : "") + (h > 0 ? h + "s " : "") + (m > 0 ? m + "d" : "az");
    }

    private PunishmentParsed parseDurationAndReason(String[] args) {
        if (args.length >= 2 && PunishmentManager.isDurationToken(args[1])) {
            long dur = PunishmentManager.parseDurationMillis(args[1]);
            String reason = args.length >= 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "Kural ihlali";
            return new PunishmentParsed(dur, reason);
        }
        String reason = args.length >= 2 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)) : "Kural ihlali";
        return new PunishmentParsed(-1, reason);
    }

    private record PunishmentParsed(long durationMs, String reason) {}
}
