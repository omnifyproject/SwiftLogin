package com.swiftlogin.platform.paper.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.bukkit.configuration.file.FileConfiguration;

public final class ConfigLoader {

  public static final int BUNDLED_CONFIG_VERSION = 1;
  public static final String DEFAULT_LANGUAGE = "en";

  private static final int DEFAULT_LOGIN_TIMEOUT_SECONDS = 60;
  private static final int DEFAULT_REMINDER_INTERVAL_SECONDS = 10;
  private static final int DEFAULT_MAX_FAILED_ATTEMPTS = 5;
  private static final boolean DEFAULT_REQUIRE_PASSWORD_CONFIRMATION = true;
  private static final String DEFAULT_NAME_PATTERN = "^[A-Za-z0-9_]{3,16}$";
  private static final int DEFAULT_PASSWORD_MIN_LENGTH = 8;
  private static final int DEFAULT_PASSWORD_MAX_LENGTH = 64;

  private static final int DEFAULT_HASHING_MEMORY_KIB = 19456;
  private static final int DEFAULT_HASHING_ITERATIONS = 2;
  private static final int DEFAULT_HASHING_PARALLELISM = 1;
  private static final int DEFAULT_HASHING_THREADS = 0;
  private static final int DEFAULT_HASHING_QUEUE_SIZE = 32;

  private static final String DEFAULT_STORAGE_TYPE = "sqlite";
  private static final String DEFAULT_STORAGE_SQLITE_FILE = "accounts.db";
  private static final boolean DEFAULT_PRIVACY_STORE_IP = true;

  private ConfigLoader() {}

  public static ConfigLoadResult load(FileConfiguration config) {
    return load(config, lang -> "en".equalsIgnoreCase(lang) || "id".equalsIgnoreCase(lang));
  }

  public static ConfigLoadResult load(FileConfiguration config, Predicate<String> languageExists) {
    Objects.requireNonNull(config, "config cannot be null");
    Objects.requireNonNull(languageExists, "languageExists cannot be null");

    List<String> errors = new ArrayList<>();
    List<String> warnings = new ArrayList<>();

    int configVersion = config.getInt("config-version", BUNDLED_CONFIG_VERSION);
    if (config.contains("config-version") && configVersion < BUNDLED_CONFIG_VERSION) {
      warnings.add(
          "config-version: version "
              + configVersion
              + " is older than bundled version "
              + BUNDLED_CONFIG_VERSION
              + ", new options may be missing");
    }

    String configuredLanguage = config.getString("language", DEFAULT_LANGUAGE);
    String language = DEFAULT_LANGUAGE;
    if (configuredLanguage == null || configuredLanguage.isBlank()) {
      warnings.add("language: not specified or blank, using default 'en'");
    } else if (!languageExists.test(configuredLanguage.trim())) {
      warnings.add(
          "language: language file for '"
              + configuredLanguage.trim()
              + "' not found, falling back to 'en'");
    } else {
      language = configuredLanguage.trim().toLowerCase(Locale.ROOT);
    }

    int loginTimeoutSeconds =
        config.getInt("auth.login-timeout-seconds", DEFAULT_LOGIN_TIMEOUT_SECONDS);
    if (loginTimeoutSeconds < 10 || loginTimeoutSeconds > 600) {
      errors.add("auth.login-timeout-seconds: value must be between 10 and 600 seconds");
    }

    int reminderIntervalSeconds =
        config.getInt("auth.reminder-interval-seconds", DEFAULT_REMINDER_INTERVAL_SECONDS);
    if (reminderIntervalSeconds < 2 || reminderIntervalSeconds > 60) {
      errors.add("auth.reminder-interval-seconds: value must be between 2 and 60 seconds");
    } else if (reminderIntervalSeconds >= loginTimeoutSeconds) {
      errors.add(
          "auth.reminder-interval-seconds: value must be smaller than auth.login-timeout-seconds");
    }

    int maxFailedAttempts = config.getInt("auth.max-failed-attempts", DEFAULT_MAX_FAILED_ATTEMPTS);
    if (maxFailedAttempts < 1 || maxFailedAttempts > 20) {
      errors.add("auth.max-failed-attempts: value must be between 1 and 20");
    }

    boolean requirePasswordConfirmation =
        config.getBoolean(
            "auth.require-password-confirmation", DEFAULT_REQUIRE_PASSWORD_CONFIRMATION);

    String namePattern = config.getString("auth.name-pattern", DEFAULT_NAME_PATTERN);
    Pattern compiledNamePattern = null;
    if (namePattern == null || namePattern.isBlank()) {
      errors.add("auth.name-pattern: pattern cannot be empty");
    } else {
      try {
        compiledNamePattern = Pattern.compile(namePattern);
      } catch (PatternSyntaxException e) {
        errors.add("auth.name-pattern: invalid regular expression (" + e.getMessage() + ")");
      }
    }

    int minLength = config.getInt("auth.password.min-length", DEFAULT_PASSWORD_MIN_LENGTH);
    if (minLength < 6 || minLength > 64) {
      errors.add("auth.password.min-length: value must be between 6 and 64");
    }

    int maxLength = config.getInt("auth.password.max-length", DEFAULT_PASSWORD_MAX_LENGTH);
    if (maxLength < minLength || maxLength > 128) {
      errors.add(
          "auth.password.max-length: value must be at least min-length ("
              + minLength
              + ") and at most 128");
    }

    List<String> rawCommands = config.getStringList("auth.extra-allowed-commands");
    List<String> extraAllowedCommands = new ArrayList<>();
    if (rawCommands != null) {
      for (String command : rawCommands) {
        if (command == null || command.isBlank()) {
          continue;
        }
        String normalized = command.trim().toLowerCase(Locale.ROOT);
        while (normalized.startsWith("/")) {
          normalized = normalized.substring(1);
        }
        if (!normalized.isEmpty()) {
          extraAllowedCommands.add(normalized);
        }
      }
    }

    int memoryKib = config.getInt("hashing.memory-kib", DEFAULT_HASHING_MEMORY_KIB);
    if (memoryKib < 8192) {
      errors.add("hashing.memory-kib: value must be at least 8192 KiB");
    }

    int iterations = config.getInt("hashing.iterations", DEFAULT_HASHING_ITERATIONS);
    if (iterations < 1) {
      errors.add("hashing.iterations: value must be at least 1");
    }

    int parallelism = config.getInt("hashing.parallelism", DEFAULT_HASHING_PARALLELISM);
    if (parallelism < 1 || parallelism > 16) {
      errors.add("hashing.parallelism: value must be between 1 and 16");
    }

    int threads = config.getInt("hashing.threads", DEFAULT_HASHING_THREADS);
    if (threads < 0 || threads > 16) {
      errors.add("hashing.threads: value must be between 0 and 16");
    }

    int queueSize = config.getInt("hashing.queue-size", DEFAULT_HASHING_QUEUE_SIZE);
    if (queueSize < 1 || queueSize > 1024) {
      errors.add("hashing.queue-size: value must be between 1 and 1024");
    }

    String storageType = config.getString("storage.type", DEFAULT_STORAGE_TYPE);
    if (storageType == null || !storageType.trim().equalsIgnoreCase("sqlite")) {
      errors.add("storage.type: storage type must be 'sqlite' in this version");
    } else {
      storageType = "sqlite";
    }

    String sqliteFile = config.getString("storage.sqlite-file", DEFAULT_STORAGE_SQLITE_FILE);
    if (sqliteFile == null || sqliteFile.isBlank()) {
      errors.add("storage.sqlite-file: filename cannot be empty");
    } else {
      sqliteFile = sqliteFile.trim();
      if (sqliteFile.contains("/") || sqliteFile.contains("\\") || sqliteFile.contains("..")) {
        errors.add(
            "storage.sqlite-file: filename must not contain path separators or directory traversal ('..')");
      }
    }

    boolean storeIp = config.getBoolean("privacy.store-ip", DEFAULT_PRIVACY_STORE_IP);

    if (!errors.isEmpty()) {
      return new ConfigLoadResult.Failure(errors, warnings);
    }

    SwiftLoginConfig.AuthConfig authConfig =
        new SwiftLoginConfig.AuthConfig(
            loginTimeoutSeconds,
            reminderIntervalSeconds,
            maxFailedAttempts,
            requirePasswordConfirmation,
            namePattern != null ? namePattern : DEFAULT_NAME_PATTERN,
            compiledNamePattern != null
                ? compiledNamePattern
                : Pattern.compile(DEFAULT_NAME_PATTERN),
            new SwiftLoginConfig.PasswordConfig(minLength, maxLength),
            extraAllowedCommands);

    SwiftLoginConfig.HashingConfig hashingConfig =
        new SwiftLoginConfig.HashingConfig(memoryKib, iterations, parallelism, threads, queueSize);

    SwiftLoginConfig.StorageConfig storageConfig =
        new SwiftLoginConfig.StorageConfig(
            storageType != null ? storageType : DEFAULT_STORAGE_TYPE,
            sqliteFile != null ? sqliteFile : DEFAULT_STORAGE_SQLITE_FILE);

    SwiftLoginConfig.PrivacyConfig privacyConfig = new SwiftLoginConfig.PrivacyConfig(storeIp);

    SwiftLoginConfig resultConfig =
        new SwiftLoginConfig(
            configVersion, language, authConfig, hashingConfig, storageConfig, privacyConfig);

    return new ConfigLoadResult.Success(resultConfig, warnings);
  }
}
