package com.novaris.bans;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

import java.util.List;

public class PunishmentListener implements Listener {

    private final NovarisBanPlugin plugin;

    public PunishmentListener(NovarisBanPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        String uuid = e.getUniqueId().toString();
        String name = e.getName();
        String ip = e.getAddress().getHostAddress();

        plugin.getDb().recordIp(uuid, name, ip);

        Punishment ban = plugin.getDb().getActivePunishment("BAN", uuid, name, null);
        if (ban == null) {
            ban = plugin.getDb().getActivePunishment("IP_BAN", null, null, ip);
        }

        if (ban != null) {
            List<String> lines = plugin.getConfig().getStringList("messages.ban-screen");
            String text = String.join("\n", lines)
                    .replace("%reason%", ban.reason())
                    .replace("%actor%", ban.actor())
                    .replace("%duration%", ban.formatRemaining());
            Component comp = LegacyComponentSerializer.legacyAmpersand().deserialize(text);
            e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, comp);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent e) {
        var p = e.getPlayer();
        String uuid = p.getUniqueId().toString();
        String name = p.getName();
        String ip = p.getAddress() != null ? p.getAddress().getAddress().getHostAddress() : null;

        Punishment mute = plugin.getDb().getActivePunishment("MUTE", uuid, name, null);
        if (mute == null && ip != null) {
            mute = plugin.getDb().getActivePunishment("IP_MUTE", null, null, ip);
        }

        if (mute != null) {
            e.setCancelled(true);
            String msg = plugin.getConfig().getString("messages.mute-notify", "&cSusturulmus durumdasin!")
                    .replace("%duration%", mute.formatRemaining())
                    .replace("%reason%", mute.reason());
            p.sendMessage(plugin.color(plugin.getPrefix() + msg));
        }
    }
}
