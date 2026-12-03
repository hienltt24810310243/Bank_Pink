package com.epu.bank.net;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * Lớp tiện ích bảo mật tầng Socket TCP (HMAC-SHA256 & chống tấn công phát lại Replay)
 */
public final class SocketSecurityUtil {
    private static final String HMAC_ALGO = "HmacSHA256";
    private static final String SHARED_SECRET = "EPU_BANK_2026_SOCKET_SECRET_KEY";
    private static final long MAX_CLOCK_SKEW_MS = 60_000L;

    private SocketSecurityUtil() {}

    public static void signRequest(BankSocketProtocol.SocketRequest req) {
        if (req.getTimestamp() == 0) {
            req.setTimestamp(System.currentTimeMillis());
        }
        if (req.getNonce() == null || req.getNonce().isEmpty()) {
            req.setNonce(UUID.randomUUID().toString().substring(0, 12));
        }
        req.setSignature(computeHmac(buildCanonicalPayload(req)));
    }

    public static boolean verifyRequest(BankSocketProtocol.SocketRequest req) {
        if (req == null || req.getCommand() == null || req.getSignature() == null || req.getNonce() == null) {
            return false;
        }
        long age = Math.abs(System.currentTimeMillis() - req.getTimestamp());
        if (age > MAX_CLOCK_SKEW_MS) {
            return false;
        }
        String expected = computeHmac(buildCanonicalPayload(req));
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                req.getSignature().getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String buildCanonicalPayload(BankSocketProtocol.SocketRequest req) {
        return String.join("|",
                safe(req.getCommand()),
                safe(req.getStationId()),
                safe(req.getAccountNumber()),
                safe(req.getTargetAccount()),
                String.valueOf(Math.round(req.getAmount())),
                String.valueOf(req.getTimestamp()),
                safe(req.getNonce())
        );
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String computeHmac(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            SecretKeySpec keySpec = new SecretKeySpec(SHARED_SECRET.getBytes(StandardCharsets.UTF_8), HMAC_ALGO);
            mac.init(keySpec);
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
