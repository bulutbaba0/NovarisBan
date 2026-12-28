package com.novaris.bans;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PunishmentManager {

    private static final Pattern DURATION_PATTERN = Pattern.compile("^(\\d+)([smhdwSMHDW])$");

    public static long parseDurationMillis(String token) {
        if (token == null) return -1;
        Matcher m = DURATION_PATTERN.matcher(token.trim());
        if (!m.matches()) return -1;

        long val = Long.parseLong(m.group(1));
        return switch (m.group(2).toLowerCase(Locale.ROOT)) {
            case "s" -> val * 1000L;
            case "m" -> val * 60_000L;
            case "h" -> val * 3_600_000L;
            case "d" -> val * 86_400_000L;
            case "w" -> val * 604_800_000L;
            default -> -1;
        };
    }

    public static boolean isDurationToken(String token) {
        return parseDurationMillis(token) > 0;
    }
}
