package com.bebone.sales.common;

import java.security.SecureRandom;

public final class SalesReference {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] ALPHANUM = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();

    private SalesReference() {}

    public static String generate(String prefix) {
        char[] suffix = new char[16];
        for (int i = 0; i < suffix.length; i++) suffix[i] = ALPHANUM[RANDOM.nextInt(ALPHANUM.length)];
        return prefix + "-" + new String(suffix);
    }
}
