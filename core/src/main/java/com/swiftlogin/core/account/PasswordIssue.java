package com.swiftlogin.core.account;

/** Specific validation rule violated by a password candidate. */
public enum PasswordIssue {
  TOO_SHORT,
  TOO_LONG,
  CONTAINS_WHITESPACE,
  SAME_AS_NAME
}
