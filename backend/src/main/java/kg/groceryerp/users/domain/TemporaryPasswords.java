package kg.groceryerp.users.domain;

import java.security.SecureRandom;

/**
 * Временный пароль, который генерирует сервер (SECURITY §2.1): 12 символов из алфавита без
 * похожих знаков (нет 0/O, 1/l/I), чтобы его можно было продиктовать сотруднику. ≈ 70 бит энтропии.
 */
public final class TemporaryPasswords {

    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    public static final int LENGTH = 12;

    private final SecureRandom random = new SecureRandom();

    public String generate() {
        StringBuilder password = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            password.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return password.toString();
    }
}
