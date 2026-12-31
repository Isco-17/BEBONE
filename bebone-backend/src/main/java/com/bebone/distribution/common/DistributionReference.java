package com.bebone.distribution.common;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

public final class DistributionReference {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private DistributionReference() {}

    public static String generate(String prefix) {
        String date = LocalDate.now(ZoneOffset.UTC).format(DATE);
        int suffix = RANDOM.nextInt(900000) + 100000;
        return prefix + "-" + date + "-" + suffix;
    }
}
