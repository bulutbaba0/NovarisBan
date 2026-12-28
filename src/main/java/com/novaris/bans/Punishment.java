package com.novaris.bans;

public record Punishment(
        long id,
        String type,        // BAN, MUTE, IP_BAN, IP_MUTE
        String targetUuid,
        String targetName,
        String ip,
        String actor,
        String reason,
        long createdAt,
        long expiresAt,     // -1 = sinirsiz
        boolean active
) {
    public boolean isExpired() {
        return expiresAt > 0 && System.currentTimeMillis() >= expiresAt;
    }

    public String formatRemaining() {
        if (expiresAt <= 0) return "Sinirsiz";
        long diff = expiresAt - System.currentTimeMillis();
        if (diff <= 0) return "Suresi doldu";

        long sec = diff / 1000;
        long days = sec / 86400;
        long hours = (sec % 86400) / 3600;
        long mins = (sec % 3600) / 60;
        long secs = sec % 60;

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("g ");
        if (hours > 0) sb.append(hours).append("s ");
        if (mins > 0) sb.append(mins).append("d ");
        if (sb.length() == 0) sb.append(secs).append("sn");
        return sb.toString().trim();
    }
}
