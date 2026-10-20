package com.swiftlogin.core.storage;

import com.swiftlogin.core.account.Account;
import com.swiftlogin.core.account.NewAccount;
import java.util.Optional;

/**
 * Blocking repository for persistent account storage.
 *
 * <p>All methods in this interface are blocking and must be called only from the dedicated storage
 * executor thread. They must never be invoked on the server main thread.
 */
public interface AccountRepository extends AutoCloseable {

  /**
   * Looks up an account by its normalized lower-cased username.
   *
   * @param nameLower normalized username
   * @return account if found, or empty
   */
  Optional<Account> findByNameLower(String nameLower);

  /**
   * Inserts a new account.
   *
   * @param account account to insert
   * @return true if inserted, false if nameLower already exists
   */
  boolean insert(NewAccount account);

  /**
   * Updates an existing account's password hash.
   *
   * @param nameLower normalized username
   * @param phcHash new PHC password hash
   * @return true if an account row was updated, false if not found
   */
  boolean updatePasswordHash(String nameLower, String phcHash);

  /**
   * Records a successful login timestamp and IP address.
   *
   * @param nameLower normalized username
   * @param atMillis epoch timestamp in milliseconds
   * @param ip client IP address, or null if IP storing is disabled
   */
  void recordLogin(String nameLower, long atMillis, String ip);

  /**
   * Deletes an account by its normalized username.
   *
   * @param nameLower normalized username
   * @return true if an account was deleted, false if not found
   */
  boolean delete(String nameLower);

  /** Closes the underlying database connection and releases resources. */
  @Override
  void close();
}
