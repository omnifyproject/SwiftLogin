package com.swiftlogin.core.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

  private final PasswordPolicy policy = new PasswordPolicy(8, 64);

  @Test
  void acceptsValidPassword() {
    Optional<PasswordIssue> issue = policy.check("Steve", "ValidP@ssw0rd".toCharArray());
    assertTrue(issue.isEmpty());
  }

  @Test
  void rejectsTooShortPassword() {
    Optional<PasswordIssue> issue = policy.check("Steve", "short".toCharArray());
    assertTrue(issue.isPresent());
    assertEquals(PasswordIssue.TOO_SHORT, issue.get());
  }

  @Test
  void rejectsTooLongPassword() {
    char[] longPassword = "a".repeat(65).toCharArray();
    Optional<PasswordIssue> issue = policy.check("Steve", longPassword);
    assertTrue(issue.isPresent());
    assertEquals(PasswordIssue.TOO_LONG, issue.get());
  }

  @Test
  void rejectsWhitespaceCharacters() {
    Optional<PasswordIssue> space = policy.check("Steve", "password with space".toCharArray());
    assertTrue(space.isPresent());
    assertEquals(PasswordIssue.CONTAINS_WHITESPACE, space.get());

    Optional<PasswordIssue> tab = policy.check("Steve", "password\twithtab".toCharArray());
    assertTrue(tab.isPresent());
    assertEquals(PasswordIssue.CONTAINS_WHITESPACE, tab.get());
  }

  @Test
  void rejectsPasswordMatchingPlayerNameCaseInsensitively() {
    Optional<PasswordIssue> exact = policy.check("StevePlayer", "StevePlayer".toCharArray());
    assertTrue(exact.isPresent());
    assertEquals(PasswordIssue.SAME_AS_NAME, exact.get());

    Optional<PasswordIssue> lower = policy.check("StevePlayer", "steveplayer".toCharArray());
    assertTrue(lower.isPresent());
    assertEquals(PasswordIssue.SAME_AS_NAME, lower.get());

    Optional<PasswordIssue> upper = policy.check("steveplayer", "STEVEPLAYER".toCharArray());
    assertTrue(upper.isPresent());
    assertEquals(PasswordIssue.SAME_AS_NAME, upper.get());
  }
}
