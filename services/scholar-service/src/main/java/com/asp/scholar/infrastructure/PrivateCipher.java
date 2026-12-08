package com.asp.scholar.infrastructure;

import com.asp.scholar.domain.ClaimProblem;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/** 申请快照与私有文件使用带独立随机 nonce 的认证加密。 */
public final class PrivateCipher {
    private static final int NONCE_SIZE = 12;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec key;

    public PrivateCipher(String configuration) {
        if (configuration.isEmpty()) {
            key = null;
            return;
        }
        byte[] decoded = Base64.getDecoder().decode(configuration);
        if (decoded.length != 32) {
            throw new IllegalArgumentException("ASP_CLAIM_PRIVATE_KEY 必须配置 Base64 编码的 32 字节密钥");
        }
        key = new SecretKeySpec(decoded, "AES");
    }

    public byte[] seal(byte[] clear, String context) {
        byte[] nonce = new byte[NONCE_SIZE];
        RANDOM.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce, context).doFinal(clear);
            byte[] result = Arrays.copyOf(nonce, NONCE_SIZE + encrypted.length);
            System.arraycopy(encrypted, 0, result, NONCE_SIZE, encrypted.length);
            return result;
        } catch (GeneralSecurityException failure) {
            throw unavailable();
        }
    }

    public byte[] open(byte[] encrypted, String context) {
        if (encrypted.length < NONCE_SIZE + 16) {
            throw unavailable();
        }
        try {
            return cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(encrypted, NONCE_SIZE), context)
                    .doFinal(encrypted, NONCE_SIZE, encrypted.length - NONCE_SIZE);
        } catch (GeneralSecurityException failure) {
            throw unavailable();
        }
    }

    private Cipher cipher(int mode, byte[] nonce, String context) throws GeneralSecurityException {
        if (key == null) {
            throw unavailable();
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static ClaimProblem unavailable() {
        return new ClaimProblem(50301, "私有数据存储不可用");
    }
}
