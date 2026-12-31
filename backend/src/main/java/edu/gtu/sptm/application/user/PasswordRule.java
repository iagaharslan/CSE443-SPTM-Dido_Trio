package edu.gtu.sptm.application.user;

/** New passwords contain at least one digit and one symbol (SDD 3.5.2); the length is checked with {@code @Size}. */
public final class PasswordRule {

    public static final String REGEX = "(?s)(?=.*\\d)(?=.*[^\\p{L}\\p{N}\\s]).*";
    public static final String MESSAGE = "must contain at least one digit and one symbol";

    private PasswordRule() {
    }
}
