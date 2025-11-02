package com.alensw.nflstats.ingest;

import java.io.InputStream;
import java.security.MessageDigest;

public final class HashingUtil {
    private HashingUtil() {}

    public static String sha256Hex(InputStream in) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[8192];
        int r;
        while ((r = in.read(buf)) != -1) md.update(buf, 0, r);
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
