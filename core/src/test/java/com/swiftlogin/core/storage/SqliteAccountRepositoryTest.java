package com.swiftlogin.core.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.swiftlogin.core.account.Account;
import com.swiftlogin.core.account.NameNormalizer;
import com.swiftlogin.core.account.NewAccount;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteAccountRepositoryTest {

  @Test
  void insertThenFind(@TempDir Path tempDir) {
    Path dbFile = tempDir.resolve("test.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      NewAccount newAccount =
          new NewAccount("steve", "Steve", "$argon2id$v=19$...", 1700000000000L, "192.168.1.1");
      boolean inserted = repository.insert(newAccount);
      assertTrue(inserted);

      Optional<Account> found = repository.findByNameLower("steve");
      assertTrue(found.isPresent());
      Account account = found.get();
      assertEquals("steve", account.nameLower());
      assertEquals("Steve", account.realName());
      assertEquals("$argon2id$v=19$...", account.passwordHash());
      assertEquals(1700000000000L, account.registeredAt());
      assertEquals("192.168.1.1", account.registeredIp());
      assertNull(account.lastLoginAt());
      assertNull(account.lastIp());
    }
  }

  @Test
  void secondInsertWithSameNameLowerReturnsFalseAndKeepsFirst(@TempDir Path tempDir) {
    Path dbFile = tempDir.resolve("test.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      NewAccount first =
          new NewAccount("steve", "Steve", "first-hash", 1700000000000L, "127.0.0.1");
      NewAccount second =
          new NewAccount("steve", "Steve2", "second-hash", 1700000050000L, "127.0.0.2");

      assertTrue(repository.insert(first));
      assertFalse(repository.insert(second));

      Optional<Account> found = repository.findByNameLower("steve");
      assertTrue(found.isPresent());
      assertEquals("first-hash", found.get().passwordHash());
      assertEquals("Steve", found.get().realName());
    }
  }

  @Test
  void nameNormalizerCollision(@TempDir Path tempDir) {
    Path dbFile = tempDir.resolve("test.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      String key1 = NameNormalizer.toKey("Steve");
      String key2 = NameNormalizer.toKey("steve");
      assertEquals(key1, key2);

      NewAccount account1 = new NewAccount(key1, "Steve", "hash-steve", 1700000000000L, null);
      NewAccount account2 = new NewAccount(key2, "steve", "hash-lower", 1700000010000L, null);

      assertTrue(repository.insert(account1));
      assertFalse(repository.insert(account2));
    }
  }

  @Test
  void updatePasswordHash(@TempDir Path tempDir) {
    Path dbFile = tempDir.resolve("test.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      NewAccount account = new NewAccount("alex", "Alex", "old-hash", 1700000000000L, null);
      repository.insert(account);

      boolean updated = repository.updatePasswordHash("alex", "new-rehashed");
      assertTrue(updated);

      Optional<Account> found = repository.findByNameLower("alex");
      assertTrue(found.isPresent());
      assertEquals("new-rehashed", found.get().passwordHash());

      assertFalse(repository.updatePasswordHash("nonexistent", "hash"));
    }
  }

  @Test
  void recordLogin(@TempDir Path tempDir) {
    Path dbFile = tempDir.resolve("test.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      NewAccount account = new NewAccount("alex", "Alex", "hash", 1700000000000L, null);
      repository.insert(account);

      repository.recordLogin("alex", 1700000099000L, "10.0.0.1");

      Optional<Account> found = repository.findByNameLower("alex");
      assertTrue(found.isPresent());
      assertEquals(1700000099000L, found.get().lastLoginAt());
      assertEquals("10.0.0.1", found.get().lastIp());
    }
  }

  @Test
  void deleteAccount(@TempDir Path tempDir) {
    Path dbFile = tempDir.resolve("test.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      NewAccount account = new NewAccount("alex", "Alex", "hash", 1700000000000L, null);
      repository.insert(account);

      assertTrue(repository.delete("alex"));
      assertFalse(repository.findByNameLower("alex").isPresent());
    }
  }

  @Test
  void deleteMissingAccountReturnsFalse(@TempDir Path tempDir) {
    Path dbFile = tempDir.resolve("test.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      assertFalse(repository.delete("missing-user"));
    }
  }

  @Test
  void migratingFreshFileSetsUserVersionToOne(@TempDir Path tempDir) throws Exception {
    Path dbFile = tempDir.resolve("fresh.db");
    try (SqliteAccountRepository repository = new SqliteAccountRepository(dbFile)) {
      assertNotNull(repository);
    }

    try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
        Statement stmt = conn.createStatement();
        ResultSet rs = stmt.executeQuery("PRAGMA user_version;")) {
      assertTrue(rs.next());
      assertEquals(1, rs.getInt(1));
    }
  }

  @Test
  void openingFileWithHigherUserVersionThrowsStorageException(@TempDir Path tempDir)
      throws Exception {
    Path dbFile = tempDir.resolve("future.db");
    try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
        Statement stmt = conn.createStatement()) {
      stmt.execute("PRAGMA user_version = 99;");
    }

    StorageException ex =
        assertThrows(StorageException.class, () -> new SqliteAccountRepository(dbFile));
    assertTrue(ex.getMessage().contains("newer than supported version"));
  }
}
