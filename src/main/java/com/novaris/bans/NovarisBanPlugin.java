package com.novaris.bans;

import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.List;

public class NovarisBanPlugin extends JavaPlugin {

    private DatabaseManager db;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.db = new DatabaseManager(this);

        try {
            db.connect();
        } catch (SQLException e) {
            getLogger().severe("Veritabani baglantisi basarisiz: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        BanCommand executor = new BanCommand(this);
        List<String> cmds = List.of(
                "ban", "unban", "mute", "unmute",
                "banip", "unbanip", "muteip", "unmuteip",
                "dupeip", "checkban", "checkmute"
        );
        for (String cmd : cmds) {
            PluginCommand pc = getCommand(cmd);
            if (pc != null) {
                pc.setExecutor(executor);
            }
        }

        getServer().getPluginManager().registerEvents(new PunishmentListener(this), this);
        getLogger().info("NovarisBan aktif!");
    }

    @Override
    public void onDisable() {
        if (db != null) {
            db.close();
            db = null;
        }
    }

    public DatabaseManager getDb() {
        return db;
    }

    public String getPrefix() {
        return getConfig().getString("prefix", "&c&lNovarisBan &8» &7");
    }

    public String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
