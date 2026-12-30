package kr.ac.dju.timetable.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/** Hashes new passwords with Argon2id and still checks the PBKDF2 hashes of older accounts. */
public final class Passwords {
    // OWASP minimum for Argon2id: 19 MiB of memory, 2 passes, 1 lane.
    private static final int MEMORY_KIB = 19_456;
    private static final int PASSES = 2;
    private static final int LANES = 1;
    private static final int HASH_BYTES = 32;
    // Each check fills a processor, so the rest wait in order. The page gives up after 20 seconds.
    private static final Semaphore TURNS = new Semaphore(Math.max(1, Runtime.getRuntime().availableProcessors()), true);
    private static final long MAX_WAIT_SECONDS = 15;
    private static final SecureRandom RANDOM = new SecureRandom();

    private interface Work<T> { T run() throws GeneralSecurityException; }

    private Passwords() {}

    public static String hash(String password) throws GeneralSecurityException {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] hash = inTurn(() -> argon2(password, salt, MEMORY_KIB, PASSES, LANES));
        var encoder = Base64.getEncoder().withoutPadding();
        return "$argon2id$v=19$m=" + MEMORY_KIB + ",t=" + PASSES + ",p=" + LANES
                + "$" + encoder.encodeToString(salt) + "$" + encoder.encodeToString(hash);
    }

    public static boolean verify(String password, String stored) throws GeneralSecurityException {
        if (stored == null) return false;
        try {
            return stored.startsWith("$argon2id$") ? verifyArgon2(password, stored) : verifyPbkdf2(password, stored);
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    private static boolean verifyArgon2(String password, String stored) throws GeneralSecurityException {
        String[] parts = stored.split("\\$");
        if (parts.length != 6 || !parts[2].equals("v=19")
                || !parts[3].matches("m=[0-9]{1,6},t=[0-9]{1,2},p=[0-9]")) return false;
        String[] costs = parts[3].split("[^0-9]+");
        byte[] salt = Base64.getDecoder().decode(parts[4]);
        byte[] expected = Base64.getDecoder().decode(parts[5]);
        if (expected.length != HASH_BYTES) return false;
        byte[] actual = inTurn(() -> argon2(password, salt, Integer.parseInt(costs[1]),
                Integer.parseInt(costs[2]), Integer.parseInt(costs[3])));
        return MessageDigest.isEqual(expected, actual);
    }

    private static boolean verifyPbkdf2(String password, String stored) throws GeneralSecurityException {
        String[] parts = stored.split("\\$");
        if (parts.length != 4 || !"pbkdf2_sha256".equals(parts[0])) return false;
        int iterations = Integer.parseInt(parts[1]);
        if (iterations < 100_000 || iterations > 1_000_000) return false;
        byte[] salt = Base64.getDecoder().decode(parts[2]);
        byte[] expected = Base64.getDecoder().decode(parts[3]);
        return MessageDigest.isEqual(expected, inTurn(() -> pbkdf2(password, salt, iterations)));
    }

    private static <T> T inTurn(Work<T> work) throws GeneralSecurityException {
        try {
            if (!TURNS.tryAcquire(MAX_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new AppException(503, "지금 가입과 로그인이 몰리고 있습니다. 잠시 후 다시 시도하세요.");
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new GeneralSecurityException("Interrupted while waiting for a password check", error);
        }
        try {
            return work.run();
        } finally {
            TURNS.release();
        }
    }

    private static byte[] argon2(String password, byte[] salt, int memory, int passes, int lanes) {
        var generator = new Argon2BytesGenerator();
        generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13).withSalt(salt)
                .withMemoryAsKB(memory).withIterations(passes).withParallelism(lanes).build());
        byte[] hash = new byte[HASH_BYTES];
        generator.generateBytes(password.getBytes(StandardCharsets.UTF_8), hash);
        return hash;
    }

    private static byte[] pbkdf2(String password, byte[] salt, int iterations) throws GeneralSecurityException {
        PBEKeySpec specification = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(specification).getEncoded();
        } finally {
            specification.clearPassword();
        }
    }
}
