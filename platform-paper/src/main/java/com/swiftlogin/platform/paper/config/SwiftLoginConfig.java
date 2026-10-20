package com.swiftlogin.platform.paper.config;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

public record SwiftLoginConfig(
    int configVersion,
    String language,
    AuthConfig auth,
    HashingConfig hashing,
    StorageConfig storage,
    PrivacyConfig privacy) {

  public SwiftLoginConfig {
    Objects.requireNonNull(language, "language cannot be null");
    Objects.requireNonNull(auth, "auth cannot be null");
    Objects.requireNonNull(hashing, "hashing cannot be null");
    Objects.requireNonNull(storage, "storage cannot be null");
    Objects.requireNonNull(privacy, "privacy cannot be null");
  }

  public record AuthConfig(
      int loginTimeoutSeconds,
      int reminderIntervalSeconds,
      int maxFailedAttempts,
      boolean requirePasswordConfirmation,
      String namePattern,
      Pattern compiledNamePattern,
      PasswordConfig password,
      List<String> extraAllowedCommands) {

    public AuthConfig {
      Objects.requireNonNull(namePattern, "namePattern cannot be null");
      Objects.requireNonNull(compiledNamePattern, "compiledNamePattern cannot be null");
      Objects.requireNonNull(password, "password cannot be null");
      Objects.requireNonNull(extraAllowedCommands, "extraAllowedCommands cannot be null");
      extraAllowedCommands = Collections.unmodifiableList(extraAllowedCommands);
    }
  }

  public record PasswordConfig(int minLength, int maxLength) {}

  public record HashingConfig(
      int memoryKib, int iterations, int parallelism, int threads, int queueSize) {}

  public record StorageConfig(String type, String sqliteFile) {
    public StorageConfig {
      Objects.requireNonNull(type, "type cannot be null");
      Objects.requireNonNull(sqliteFile, "sqliteFile cannot be null");
    }
  }

  public record PrivacyConfig(boolean storeIp) {}
}
