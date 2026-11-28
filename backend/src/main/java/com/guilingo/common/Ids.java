package com.guilingo.common;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

public final class Ids {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    public static final String MOCK_TIME = "2026-12-01T09:30:00+08:00";

    private Ids() {
    }

    public static String requestId() {
        return id("req");
    }

    public static String id(String prefix) {
        byte[] bytes = new byte[4];
        RANDOM.nextBytes(bytes);
        return prefix + "_" + HexFormat.of().formatHex(bytes);
    }

    public static String token() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String now() {
        return OffsetDateTime.now(ZoneOffset.ofHours(8)).format(TIMESTAMP);
    }

    public static String plusMinutes(String timestamp, int minutes) {
        return OffsetDateTime.parse(timestamp).plusMinutes(minutes).format(TIMESTAMP);
    }

    public static String plusDays(String date, int days) {
        return LocalDate.parse(date).plusDays(days).toString();
    }

    public static List<String> eachDate(String start, String end) {
        List<String> dates = new ArrayList<>();
        for (String date = start; date.compareTo(end) <= 0; date = plusDays(date, 1)) {
            dates.add(date);
            if (dates.size() > 31) {
                break;
            }
        }
        return dates;
    }

    public static String atTime(String date, String time) {
        return date + "T" + time + "+08:00";
    }
}
