package com.swiftlogin.core.account;

import java.util.Objects;
import java.util.Optional;

/** Validates password complexity without keeping persistent string copies of credentials. */
public final class PasswordPolicy {

  private final int minLength;
  private final int maxLength;

  public PasswordPolicy(int minLength, int maxLength) {
    if (minLength <= 0) {
      throw new IllegalArgumentException("minLength must be positive");
    }
    if (maxLength < minLength) {
      throw new IllegalArgumentException("maxLength must be at least minLength");
    }
    this.minLength = minLength;
    this.maxLength = maxLength;
  }

  public int minLength() {
    return minLength;
  }

  public int maxLength() {
    return maxLength;
  }

  /**
   * Checks a password candidate against complexity constraints and user identity.
   *
   * @param name username to test against
   * @param password raw password characters
   * @return issue if violation detected, or empty if valid
   */
  public Optional<PasswordIssue> check(String name, char[] password) {
    Objects.requireNonNull(name, "name cannot be null");
    Objects.requireNonNull(password, "password cannot be null");

    if (password.length < minLength) {
      return Optional.of(PasswordIssue.TOO_SHORT);
    }
    if (password.length > maxLength) {
      return Optional.of(PasswordIssue.TOO_LONG);
    }

    for (char c : password) {
      if (Character.isWhitespace(c)) {
        return Optional.of(PasswordIssue.CONTAINS_WHITESPACE);
      }
    }

    if (name.length() == password.length) {
      boolean matches = true;
      for (int i = 0; i < name.length(); i++) {
        if (Character.toLowerCase(name.charAt(i)) != Character.toLowerCase(password[i])) {
          matches = false;
          break;
        }
      }
      if (matches) {
        return Optional.of(PasswordIssue.SAME_AS_NAME);
      }
    }

    return Optional.empty();
  }
}
