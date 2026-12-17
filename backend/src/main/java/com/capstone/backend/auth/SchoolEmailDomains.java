package com.capstone.backend.auth;

import java.util.Locale;

final class SchoolEmailDomains {
    private SchoolEmailDomains() {}

    static String schoolOf(String email) {
        int at = email.lastIndexOf('@');
        if (at <= 0) {
            return null;
        }

        String domain = email.substring(at + 1).toLowerCase(Locale.ROOT);
        return switch (domain) {
            case "ut.ac.kr", "a.ut.ac.kr" -> "KNUT";
            case "kku.ac.kr" -> "KONKUK_GLOCAL";
            default -> null;
        };
    }
}