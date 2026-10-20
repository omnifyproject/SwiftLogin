package com.swiftlogin.platform.paper.listener;

import com.swiftlogin.core.account.AccountService;
import com.swiftlogin.core.account.NameNormalizer;
import com.swiftlogin.core.account.NameReservations;
import com.swiftlogin.platform.paper.auth.PreLoginCache;
import com.swiftlogin.platform.paper.config.SwiftLoginConfig;
import com.swiftlogin.platform.paper.message.MessageService;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerLoginEvent;

/**
 * Handles early connection stages: username pattern validation, name reservation conflict checks,
 * asynchronous account lookup, and fail-closed reservation cleanup.
 */
public final class PreLoginListener implements Listener {

  private final AccountService accountService;
  private final NameReservations nameReservations;
  private final PreLoginCache preLoginCache;
  private final MessageService messageService;
  private final Supplier<SwiftLoginConfig> configSupplier;
  private final Logger logger;

  public PreLoginListener(
      AccountService accountService,
      NameReservations nameReservations,
      PreLoginCache preLoginCache,
      MessageService messageService,
      Supplier<SwiftLoginConfig> configSupplier,
      Logger logger) {
    this.accountService = Objects.requireNonNull(accountService, "accountService cannot be null");
    this.nameReservations =
        Objects.requireNonNull(nameReservations, "nameReservations cannot be null");
    this.preLoginCache = Objects.requireNonNull(preLoginCache, "preLoginCache cannot be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService cannot be null");
    this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier cannot be null");
    this.logger = Objects.requireNonNull(logger, "logger cannot be null");
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onAsyncPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
    String name = event.getName();
    Pattern pattern = configSupplier.get().auth().compiledNamePattern();
    if (name == null || !pattern.matcher(name).matches()) {
      event.disallow(
          AsyncPlayerPreLoginEvent.Result.KICK_OTHER, messageService.render("error.invalid-name"));
      return;
    }

    String key = NameNormalizer.toKey(name);
    if (nameReservations.isReserved(key)) {
      event.disallow(
          AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
          messageService.render("error.already-online"));
      return;
    }

    boolean registered;
    try {
      registered = accountService.isRegistered(name).get(5, TimeUnit.SECONDS);
    } catch (Throwable t) {
      logger.warning("Failed to check registration for " + name + ": " + t.getClass().getName());
      event.disallow(
          AsyncPlayerPreLoginEvent.Result.KICK_OTHER, messageService.render("error.unavailable"));
      return;
    }

    preLoginCache.put(event.getUniqueId(), name, registered);
  }

  @EventHandler(priority = EventPriority.HIGHEST)
  public void onPlayerLogin(PlayerLoginEvent event) {
    if (event.getResult() != PlayerLoginEvent.Result.ALLOWED) {
      return;
    }

    Player player = event.getPlayer();
    boolean reserved = nameReservations.reserve(player.getName(), player.getUniqueId());
    if (!reserved) {
      event.disallow(
          PlayerLoginEvent.Result.KICK_OTHER, messageService.render("error.already-online"));
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerLoginMonitor(PlayerLoginEvent event) {
    if (event.getResult() != PlayerLoginEvent.Result.ALLOWED) {
      Player player = event.getPlayer();
      nameReservations.release(player.getName(), player.getUniqueId());
    }
  }
}
