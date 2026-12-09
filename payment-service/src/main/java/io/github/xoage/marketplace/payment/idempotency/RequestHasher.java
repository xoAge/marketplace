package io.github.xoage.marketplace.payment.idempotency;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/** Хэш считаем от канонической строки. */
public final class RequestHasher {

    private RequestHasher() { }

    public static String topup(UUID accountId, BigDecimal amount) {
        return sha256("TOPUP|" + accountId + "|" + money(amount));
    }

    public static String transfer(UUID from, UUID to, BigDecimal amount, String reference) {
        // reference стоит последним: остальные поля не содержат |, разделитель однозначен
        return sha256("TRANSFER|" + from + "|" + to + "|" + money(amount) + "|"
                + (reference == null ? "" : reference));
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // SHA-256 есть в любой JVM
        }
    }
}