package com.swiftlogin.platform.paper.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ConfigLoaderTest {

  private YamlConfiguration parseYaml(String yaml) {
    YamlConfiguration config = new YamlConfiguration();
    try {
      config.load(new StringReader(yaml));
    } catch (Exception e) {
      throw new RuntimeException("Failed to parse test yaml", e);
    }
    return config;
  }

  private String validBaseYaml() {
    return """
        config-version: 1
        language: en
        auth:
          login-timeout-seconds: 60
          reminder-interval-seconds: 10
          max-failed-attempts: 5
          require-password-confirmation: true
          name-pattern: "^[A-Za-z0-9_]{3,16}$"
          password:
            min-length: 8
            max-length: 64
          extra-allowed-commands:
            - "/help"
            - "rules"
        hashing:
          memory-kib: 19456
          iterations: 2
          parallelism: 1
          threads: 0
          queue-size: 32
        storage:
          type: sqlite
          sqlite-file: accounts.db
        privacy:
          store-ip: true
        """;
  }

  @Test
  void loadsValidConfigurationSuccessfully() {
    ConfigLoadResult result = ConfigLoader.load(parseYaml(validBaseYaml()));
    assertTrue(result.isValid());
    assertTrue(result.config().isPresent());
    SwiftLoginConfig config = result.config().get();
    assertEquals("en", config.language());
    assertEquals(60, config.auth().loginTimeoutSeconds());
    assertEquals(10, config.auth().reminderIntervalSeconds());
    assertEquals(5, config.auth().maxFailedAttempts());
    assertTrue(config.auth().requirePasswordConfirmation());
    assertEquals(8, config.auth().password().minLength());
    assertEquals(64, config.auth().password().maxLength());
    assertEquals(List.of("help", "rules"), config.auth().extraAllowedCommands());
    assertEquals(19456, config.hashing().memoryKib());
    assertEquals("sqlite", config.storage().type());
    assertEquals("accounts.db", config.storage().sqliteFile());
    assertTrue(config.privacy().storeIp());
  }

  @Test
  void validatesLoginTimeoutSeconds() {
    YamlConfiguration low = parseYaml(validBaseYaml());
    low.set("auth.login-timeout-seconds", 9);
    ConfigLoadResult lowResult = ConfigLoader.load(low);
    assertFalse(lowResult.isValid());
    assertTrue(lowResult.errors().stream().anyMatch(e -> e.contains("auth.login-timeout-seconds")));

    YamlConfiguration high = parseYaml(validBaseYaml());
    high.set("auth.login-timeout-seconds", 601);
    ConfigLoadResult highResult = ConfigLoader.load(high);
    assertFalse(highResult.isValid());
    assertTrue(
        highResult.errors().stream().anyMatch(e -> e.contains("auth.login-timeout-seconds")));

    YamlConfiguration boundaryMin = parseYaml(validBaseYaml());
    boundaryMin.set("auth.login-timeout-seconds", 10);
    boundaryMin.set("auth.reminder-interval-seconds", 5);
    assertTrue(ConfigLoader.load(boundaryMin).isValid());

    YamlConfiguration boundaryMax = parseYaml(validBaseYaml());
    boundaryMax.set("auth.login-timeout-seconds", 600);
    assertTrue(ConfigLoader.load(boundaryMax).isValid());
  }

  @Test
  void validatesReminderIntervalSeconds() {
    YamlConfiguration low = parseYaml(validBaseYaml());
    low.set("auth.reminder-interval-seconds", 1);
    ConfigLoadResult lowResult = ConfigLoader.load(low);
    assertFalse(lowResult.isValid());
    assertTrue(
        lowResult.errors().stream().anyMatch(e -> e.contains("auth.reminder-interval-seconds")));

    YamlConfiguration high = parseYaml(validBaseYaml());
    high.set("auth.reminder-interval-seconds", 61);
    ConfigLoadResult highResult = ConfigLoader.load(high);
    assertFalse(highResult.isValid());
    assertTrue(
        highResult.errors().stream().anyMatch(e -> e.contains("auth.reminder-interval-seconds")));

    YamlConfiguration greaterThanTimeout = parseYaml(validBaseYaml());
    greaterThanTimeout.set("auth.login-timeout-seconds", 20);
    greaterThanTimeout.set("auth.reminder-interval-seconds", 20);
    ConfigLoadResult gttResult = ConfigLoader.load(greaterThanTimeout);
    assertFalse(gttResult.isValid());
    assertTrue(
        gttResult.errors().stream().anyMatch(e -> e.contains("auth.reminder-interval-seconds")));
  }

  @Test
  void validatesMaxFailedAttempts() {
    YamlConfiguration low = parseYaml(validBaseYaml());
    low.set("auth.max-failed-attempts", 0);
    assertFalse(ConfigLoader.load(low).isValid());

    YamlConfiguration high = parseYaml(validBaseYaml());
    high.set("auth.max-failed-attempts", 21);
    assertFalse(ConfigLoader.load(high).isValid());

    YamlConfiguration valid = parseYaml(validBaseYaml());
    valid.set("auth.max-failed-attempts", 20);
    assertTrue(ConfigLoader.load(valid).isValid());
  }

  @Test
  void validatesNamePattern() {
    YamlConfiguration invalidRegex = parseYaml(validBaseYaml());
    invalidRegex.set("auth.name-pattern", "[a-z");
    ConfigLoadResult result = ConfigLoader.load(invalidRegex);
    assertFalse(result.isValid());
    assertTrue(result.errors().stream().anyMatch(e -> e.contains("auth.name-pattern")));

    YamlConfiguration emptyPattern = parseYaml(validBaseYaml());
    emptyPattern.set("auth.name-pattern", "");
    assertFalse(ConfigLoader.load(emptyPattern).isValid());
  }

  @Test
  void validatesPasswordLength() {
    YamlConfiguration minLow = parseYaml(validBaseYaml());
    minLow.set("auth.password.min-length", 5);
    assertFalse(ConfigLoader.load(minLow).isValid());

    YamlConfiguration minHigh = parseYaml(validBaseYaml());
    minHigh.set("auth.password.min-length", 65);
    assertFalse(ConfigLoader.load(minHigh).isValid());

    YamlConfiguration maxLow = parseYaml(validBaseYaml());
    maxLow.set("auth.password.min-length", 10);
    maxLow.set("auth.password.max-length", 9);
    assertFalse(ConfigLoader.load(maxLow).isValid());

    YamlConfiguration maxHigh = parseYaml(validBaseYaml());
    maxHigh.set("auth.password.max-length", 129);
    assertFalse(ConfigLoader.load(maxHigh).isValid());

    YamlConfiguration validEdge = parseYaml(validBaseYaml());
    validEdge.set("auth.password.min-length", 6);
    validEdge.set("auth.password.max-length", 128);
    assertTrue(ConfigLoader.load(validEdge).isValid());
  }

  @Test
  void normalizesExtraAllowedCommands() {
    YamlConfiguration config = parseYaml(validBaseYaml());
    config.set("auth.extra-allowed-commands", List.of("/LOGIN", "//register", "Rules", "   "));
    ConfigLoadResult result = ConfigLoader.load(config);
    assertTrue(result.isValid());
    assertEquals(
        List.of("login", "register", "rules"), result.config().get().auth().extraAllowedCommands());
  }

  @Test
  void validatesHashingParameters() {
    YamlConfiguration memLow = parseYaml(validBaseYaml());
    memLow.set("hashing.memory-kib", 8191);
    assertFalse(ConfigLoader.load(memLow).isValid());

    YamlConfiguration iterLow = parseYaml(validBaseYaml());
    iterLow.set("hashing.iterations", 0);
    assertFalse(ConfigLoader.load(iterLow).isValid());

    YamlConfiguration parLow = parseYaml(validBaseYaml());
    parLow.set("hashing.parallelism", 0);
    assertFalse(ConfigLoader.load(parLow).isValid());

    YamlConfiguration parHigh = parseYaml(validBaseYaml());
    parHigh.set("hashing.parallelism", 17);
    assertFalse(ConfigLoader.load(parHigh).isValid());

    YamlConfiguration threadsLow = parseYaml(validBaseYaml());
    threadsLow.set("hashing.threads", -1);
    assertFalse(ConfigLoader.load(threadsLow).isValid());

    YamlConfiguration threadsHigh = parseYaml(validBaseYaml());
    threadsHigh.set("hashing.threads", 17);
    assertFalse(ConfigLoader.load(threadsHigh).isValid());

    YamlConfiguration queueLow = parseYaml(validBaseYaml());
    queueLow.set("hashing.queue-size", 0);
    assertFalse(ConfigLoader.load(queueLow).isValid());

    YamlConfiguration queueHigh = parseYaml(validBaseYaml());
    queueHigh.set("hashing.queue-size", 1025);
    assertFalse(ConfigLoader.load(queueHigh).isValid());
  }

  @Test
  void validatesStorageParameters() {
    YamlConfiguration badType = parseYaml(validBaseYaml());
    badType.set("storage.type", "mysql");
    assertFalse(ConfigLoader.load(badType).isValid());

    YamlConfiguration separator1 = parseYaml(validBaseYaml());
    separator1.set("storage.sqlite-file", "folder/accounts.db");
    assertFalse(ConfigLoader.load(separator1).isValid());

    YamlConfiguration separator2 = parseYaml(validBaseYaml());
    separator2.set("storage.sqlite-file", "folder\\accounts.db");
    assertFalse(ConfigLoader.load(separator2).isValid());

    YamlConfiguration traversal = parseYaml(validBaseYaml());
    traversal.set("storage.sqlite-file", "../accounts.db");
    assertFalse(ConfigLoader.load(traversal).isValid());

    YamlConfiguration emptyFile = parseYaml(validBaseYaml());
    emptyFile.set("storage.sqlite-file", "");
    assertFalse(ConfigLoader.load(emptyFile).isValid());
  }

  @Test
  void handlesUnknownLanguageAsWarningFallback() {
    YamlConfiguration config = parseYaml(validBaseYaml());
    config.set("language", "de");
    ConfigLoadResult result = ConfigLoader.load(config);
    assertTrue(result.isValid());
    assertEquals("en", result.config().get().language());
    assertTrue(result.warnings().stream().anyMatch(w -> w.contains("language")));
  }

  @Test
  void collectsMultipleErrorsSimultaneously() {
    YamlConfiguration bad = parseYaml(validBaseYaml());
    bad.set("auth.max-failed-attempts", 99);
    bad.set("hashing.memory-kib", 4096);
    bad.set("storage.type", "postgresql");

    ConfigLoadResult result = ConfigLoader.load(bad);
    assertFalse(result.isValid());
    assertEquals(3, result.errors().size());
    assertTrue(result.errors().get(0).contains("auth.max-failed-attempts"));
    assertTrue(result.errors().get(1).contains("hashing.memory-kib"));
    assertTrue(result.errors().get(2).contains("storage.type"));
  }

  @Test
  void fallsBackToBundledDefaultsWhenKeysAreMissing() {
    YamlConfiguration emptyConfig = new YamlConfiguration();
    ConfigLoadResult result = ConfigLoader.load(emptyConfig);
    assertTrue(result.isValid());
    SwiftLoginConfig config = result.config().get();
    assertEquals(1, config.configVersion());
    assertEquals("en", config.language());
    assertEquals(60, config.auth().loginTimeoutSeconds());
    assertEquals(10, config.auth().reminderIntervalSeconds());
    assertEquals(5, config.auth().maxFailedAttempts());
    assertEquals(19456, config.hashing().memoryKib());
    assertEquals("sqlite", config.storage().type());
    assertEquals("accounts.db", config.storage().sqliteFile());
  }
}
