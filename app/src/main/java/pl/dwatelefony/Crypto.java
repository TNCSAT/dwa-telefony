package pl.dwatelefony;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Kod parowania (160 bitów) -> osobno: adres kanału i klucz AES-256. Klucz nigdy nie opuszcza telefonów. */
final class Crypto {
    private static final String ABC = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // bez I, O, 0, 1
    private static final byte[] AAD = "dwa-telefony-v1".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RND = new SecureRandom();

    static String newCode() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 32; i++) {
            if (i > 0 && i % 4 == 0) s.append('-');
            s.append(ABC.charAt(RND.nextInt(32)));
        }
        return s.toString();
    }

    /** Zwraca kod w postaci kanonicznej albo null, gdy jest błędny. */
    static String normalize(String in) {
        StringBuilder s = new StringBuilder();
        for (char c : in.toUpperCase(Locale.ROOT).toCharArray()) {
            if (c == '-' || Character.isWhitespace(c)) continue;
            if (ABC.indexOf(c) < 0) return null;
            if (s.length() % 5 == 4) s.append('-');
            s.append(c);
        }
        return s.length() == 39 ? s.toString() : null;
    }

    static String nonce() {
        byte[] b = new byte[12];
        RND.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static byte[] derive(String code, String label) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(code.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return m.doFinal(label.getBytes(StandardCharsets.UTF_8));
    }

    static String topic(String code) throws GeneralSecurityException {
        return "dt" + Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(derive(code, "topic"), 24));
    }

    static String encrypt(String code, byte[] plain) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        RND.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(derive(code, "key"), "AES"), new GCMParameterSpec(128, iv));
        c.updateAAD(AAD);
        byte[] ct = c.doFinal(plain);
        byte[] out = Arrays.copyOf(iv, 12 + ct.length);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return Base64.getEncoder().encodeToString(out);
    }

    static byte[] decrypt(String code, String body) throws GeneralSecurityException {
        byte[] in = Base64.getDecoder().decode(body.trim());
        if (in.length < 28) throw new GeneralSecurityException("za krótka wiadomość");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(derive(code, "key"), "AES"), new GCMParameterSpec(128, in, 0, 12));
        c.updateAAD(AAD);
        return c.doFinal(in, 12, in.length - 12);
    }
}
