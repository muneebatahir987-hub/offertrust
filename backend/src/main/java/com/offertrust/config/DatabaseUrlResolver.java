package com.offertrust.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Translates a provider-style {@code DATABASE_URL} (e.g. {@code postgres://user:pass@host:5432/db?sslmode=require}
 * from Neon, Supabase, Render or Railway) into Spring datasource system properties.
 * A {@code jdbc:} URL is used as-is. Explicit {@code SPRING_DATASOURCE_*} variables always win.
 */
public final class DatabaseUrlResolver {
    private DatabaseUrlResolver() {}

    public static void applyFromEnvironment(String databaseUrl) {
        if (databaseUrl == null || databaseUrl.isBlank() || System.getenv("SPRING_DATASOURCE_URL") != null) {
            return;
        }
        String[] parts = toJdbc(databaseUrl.trim());
        System.setProperty("spring.datasource.url", parts[0]);
        if (parts[1] != null) System.setProperty("spring.datasource.username", parts[1]);
        if (parts[2] != null) System.setProperty("spring.datasource.password", parts[2]);
    }

    /** @return {jdbcUrl, username|null, password|null} */
    public static String[] toJdbc(String databaseUrl) {
        if (databaseUrl.startsWith("jdbc:")) {
            return new String[]{databaseUrl, null, null};
        }
        URI uri = URI.create(databaseUrl.replaceFirst("^postgres(ql)?://", "http://"));
        String user = null, pass = null;
        if (uri.getRawUserInfo() != null) {
            String[] up = uri.getRawUserInfo().split(":", 2);
            user = URLDecoder.decode(up[0], StandardCharsets.UTF_8);
            if (up.length > 1) pass = URLDecoder.decode(up[1], StandardCharsets.UTF_8);
        }
        int port = uri.getPort() == -1 ? 5432 : uri.getPort();
        // Neon adds channel_binding=require, which pgjdbc doesn't understand under that name; sslmode is kept.
        String rawQuery = uri.getRawQuery() == null ? "" : java.util.Arrays.stream(uri.getRawQuery().split("&"))
                .filter(p -> !p.isBlank() && !p.startsWith("channel_binding="))
                .collect(java.util.stream.Collectors.joining("&"));
        String query = rawQuery.isEmpty() ? "" : "?" + rawQuery;
        String jdbc = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getRawPath() + query;
        return new String[]{jdbc, user, pass};
    }
}
