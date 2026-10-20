package com.swiftlogin.platform.paper.auth;

import com.swiftlogin.api.event.AuthMethod;
import com.swiftlogin.api.event.PlayerAuthenticatedEvent;
import com.swiftlogin.core.account.NameNormalizer;
import com.swiftlogin.core.account.NameReservations;
import com.swiftlogin.core.auth.AuthState;
import com.swiftlogin.core.auth.AuthStateRegistry;
import com.swiftlogin.platform.paper.config.SwiftLoginConfig;
import com.swiftlogin.platform.paper.message.MessageService;
import com.swiftlogin.platform.paper.scheduler.SchedulerAdapter;
import com.swiftlogin.platform.paper.scheduler.Task;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Central coordinator managing player authentication state transitions, failed attempt limits, name
 * reservations, reminder prompts, and login session timeouts.
 */
public final class PlayerAuthCoordinator {

  private final AuthStateRegistry authStateRegistry;
  private final NameReservations nameReservations;
  private final FailedAttemptTracker failedAttempts;
  private final SchedulerAdapter schedulerAdapter;
  private final MessageService messageService;
  private final Supplier<SwiftLoginConfig> configSupplier;
  private final Clock clock;
  private final Function<UUID, Player> playerLookup;
  private final Consumer<PlayerAuthenticatedEvent> eventDispatcher;
  private final ConcurrentHashMap<UUID, PendingAuthSession> pendingSessions =
      new ConcurrentHashMap<>();

  private final Task auditTask;
  private volatile Consumer<AuthSuccessContext> onAuthenticatedHook;

  public record AuthSuccessContext(Player player, String method) {}

  public record PendingAuthSession(UUID uuid, String name, Instant joinedAt, Instant lastPromptAt) {
    public PendingAuthSession {
      Objects.requireNonNull(uuid, "uuid cannot be null");
      Objects.requireNonNull(name, "name cannot be null");
      Objects.requireNonNull(joinedAt, "joinedAt cannot be null");
      Objects.requireNonNull(lastPromptAt, "lastPromptAt cannot be null");
    }

    public PendingAuthSession withLastPromptAt(Instant newPromptAt) {
      return new PendingAuthSession(uuid, name, joinedAt, newPromptAt);
    }
  }

  public PlayerAuthCoordinator(
      AuthStateRegistry authStateRegistry,
      NameReservations nameReservations,
      FailedAttemptTracker failedAttempts,
      SchedulerAdapter schedulerAdapter,
      MessageService messageService,
      Supplier<SwiftLoginConfig> configSupplier,
      Clock clock) {
    this(
        authStateRegistry,
        nameReservations,
        failedAttempts,
        schedulerAdapter,
        messageService,
        configSupplier,
        clock,
        Bukkit::getPlayer,
        event -> {
          try {
            Bukkit.getPluginManager().callEvent(event);
          } catch (Throwable ignored) {
          }
        });
  }

  public PlayerAuthCoordinator(
      AuthStateRegistry authStateRegistry,
      NameReservations nameReservations,
      FailedAttemptTracker failedAttempts,
      SchedulerAdapter schedulerAdapter,
      MessageService messageService,
      Supplier<SwiftLoginConfig> configSupplier,
      Clock clock,
      Function<UUID, Player> playerLookup) {
    this(
        authStateRegistry,
        nameReservations,
        failedAttempts,
        schedulerAdapter,
        messageService,
        configSupplier,
        clock,
        playerLookup,
        event -> {
          try {
            Bukkit.getPluginManager().callEvent(event);
          } catch (Throwable ignored) {
          }
        });
  }

  public PlayerAuthCoordinator(
      AuthStateRegistry authStateRegistry,
      NameReservations nameReservations,
      FailedAttemptTracker failedAttempts,
      SchedulerAdapter schedulerAdapter,
      MessageService messageService,
      Supplier<SwiftLoginConfig> configSupplier,
      Clock clock,
      Function<UUID, Player> playerLookup,
      Consumer<PlayerAuthenticatedEvent> eventDispatcher) {
    this.authStateRegistry =
        Objects.requireNonNull(authStateRegistry, "authStateRegistry cannot be null");
    this.nameReservations =
        Objects.requireNonNull(nameReservations, "nameReservations cannot be null");
    this.failedAttempts = Objects.requireNonNull(failedAttempts, "failedAttempts cannot be null");
    this.schedulerAdapter =
        Objects.requireNonNull(schedulerAdapter, "schedulerAdapter cannot be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService cannot be null");
    this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier cannot be null");
    this.clock = Objects.requireNonNull(clock, "clock cannot be null");
    this.playerLookup = Objects.requireNonNull(playerLookup, "playerLookup cannot be null");
    this.eventDispatcher = eventDispatcher;

    this.auditTask = schedulerAdapter.runSyncTimer(this::auditPendingSessions, 20L, 20L);
  }

  public void setOnAuthenticatedHook(Consumer<AuthSuccessContext> hook) {
    this.onAuthenticatedHook = hook;
  }

  /**
   * Starts an unauthenticated session for a newly joined player and sends initial prompt.
   *
   * @param player joined player
   * @param initialState initial auth state
   */
  public void startSession(Player player, AuthState initialState) {
    Objects.requireNonNull(player, "player cannot be null");
    Objects.requireNonNull(initialState, "initialState cannot be null");

    String key = NameNormalizer.toKey(player.getName());
    authStateRegistry.set(key, initialState);

    Instant now = clock.instant();
    pendingSessions.put(
        player.getUniqueId(),
        new PendingAuthSession(player.getUniqueId(), player.getName(), now, now));

    String promptKey =
        (initialState == AuthState.UNAUTHENTICATED_REGISTERED) ? "prompt.login" : "prompt.register";
    messageService.send(player, promptKey);
  }

  /**
   * Transitions a player to the {@link AuthState#AUTHENTICATED} state, fires {@link
   * PlayerAuthenticatedEvent}, and resets failed attempts.
   *
   * @param player player to authenticate
   * @param method authentication method
   */
  public void setAuthenticated(Player player, AuthMethod method) {
    Objects.requireNonNull(player, "player cannot be null");
    Objects.requireNonNull(method, "method cannot be null");
    String key = NameNormalizer.toKey(player.getName());
    authStateRegistry.set(key, AuthState.AUTHENTICATED);
    failedAttempts.reset(key);
    pendingSessions.remove(player.getUniqueId());

    if (eventDispatcher != null) {
      eventDispatcher.accept(new PlayerAuthenticatedEvent(player, method));
    }

    Consumer<AuthSuccessContext> hook = onAuthenticatedHook;
    if (hook != null) {
      hook.accept(new AuthSuccessContext(player, method.name().toLowerCase(java.util.Locale.ROOT)));
    }
  }

  /**
   * Transitions a player to the {@link AuthState#AUTHENTICATED} state using string method name.
   *
   * @param player player to authenticate
   * @param method authentication method ("login", "register", "forced")
   */
  public void setAuthenticated(Player player, String method) {
    AuthMethod authMethod;
    try {
      authMethod = AuthMethod.valueOf(method.toUpperCase(java.util.Locale.ROOT));
    } catch (Exception e) {
      authMethod = AuthMethod.FORCED;
    }
    setAuthenticated(player, authMethod);
  }

  /**
   * Sets a player's state to {@link AuthState#UNAUTHENTICATED_REGISTERED}.
   *
   * @param player target player
   */
  public void setUnauthenticatedRegistered(Player player) {
    Objects.requireNonNull(player, "player cannot be null");
    String key = NameNormalizer.toKey(player.getName());
    authStateRegistry.set(key, AuthState.UNAUTHENTICATED_REGISTERED);

    Instant now = clock.instant();
    pendingSessions.put(
        player.getUniqueId(),
        new PendingAuthSession(player.getUniqueId(), player.getName(), now, now));
    messageService.send(player, "prompt.login");
  }

  /**
   * Sets a player's state to {@link AuthState#UNAUTHENTICATED_NEW}.
   *
   * @param player target player
   */
  public void setUnauthenticatedNew(Player player) {
    Objects.requireNonNull(player, "player cannot be null");
    String key = NameNormalizer.toKey(player.getName());
    authStateRegistry.set(key, AuthState.UNAUTHENTICATED_NEW);

    Instant now = clock.instant();
    pendingSessions.put(
        player.getUniqueId(),
        new PendingAuthSession(player.getUniqueId(), player.getName(), now, now));
    messageService.send(player, "prompt.register");
  }

  /**
   * Records a failed login attempt for a player, kicking if the configured threshold is reached.
   *
   * @param player target player
   * @return true if the player exceeded max attempts and was kicked
   */
  public boolean recordFailedAttempt(Player player) {
    Objects.requireNonNull(player, "player cannot be null");
    String key = NameNormalizer.toKey(player.getName());
    int attempts = failedAttempts.incrementAndGet(key);
    int max = configSupplier.get().auth().maxFailedAttempts();

    if (attempts >= max) {
      schedulerAdapter.runSync(
          () -> {
            if (player.isOnline()) {
              player.kick(messageService.render("auth.too-many-attempts"));
            }
          });
      return true;
    }
    return false;
  }

  /**
   * Resets the failed attempts counter for a player.
   *
   * @param name player username
   */
  public void resetFailedAttempts(String name) {
    failedAttempts.reset(name);
  }

  /**
   * Ends a player session upon disconnect, clearing auth state, attempts, reservations, and pending
   * prompts.
   *
   * @param player quitting player
   */
  public void endSession(Player player) {
    if (player != null) {
      String key = NameNormalizer.toKey(player.getName());
      authStateRegistry.remove(key);
      failedAttempts.reset(key);
      nameReservations.release(player.getName(), player.getUniqueId());
      pendingSessions.remove(player.getUniqueId());
    }
  }

  /** Periodic check executed every 20 ticks to send reminder prompts and kick timed-out players. */
  public void auditPendingSessions() {
    Instant now = clock.instant();
    SwiftLoginConfig config = configSupplier.get();
    long timeoutSeconds = config.auth().loginTimeoutSeconds();
    long reminderSeconds = config.auth().reminderIntervalSeconds();

    for (PendingAuthSession session : pendingSessions.values()) {
      Player player = playerLookup.apply(session.uuid());
      if (player == null || !player.isOnline()) {
        pendingSessions.remove(session.uuid());
        continue;
      }

      String key = NameNormalizer.toKey(player.getName());
      if (authStateRegistry.isAuthenticated(key)) {
        pendingSessions.remove(session.uuid());
        continue;
      }

      long elapsedSeconds = Duration.between(session.joinedAt(), now).toSeconds();
      if (elapsedSeconds >= timeoutSeconds) {
        pendingSessions.remove(session.uuid());
        player.kick(messageService.render("auth.timeout"));
        continue;
      }

      long elapsedSincePrompt = Duration.between(session.lastPromptAt(), now).toSeconds();
      if (elapsedSincePrompt >= reminderSeconds) {
        Optional<AuthState> state = authStateRegistry.get(key);
        String promptKey =
            (state.isPresent() && state.get() == AuthState.UNAUTHENTICATED_REGISTERED)
                ? "prompt.login"
                : "prompt.register";
        messageService.send(player, promptKey);
        pendingSessions.put(session.uuid(), session.withLastPromptAt(now));
      }
    }
  }

  /** Cancels the periodic audit task and clears all session tracking. */
  public void shutdown() {
    if (auditTask != null) {
      auditTask.cancel();
    }
    pendingSessions.clear();
  }

  public AuthStateRegistry authStateRegistry() {
    return authStateRegistry;
  }

  public NameReservations nameReservations() {
    return nameReservations;
  }

  public FailedAttemptTracker failedAttempts() {
    return failedAttempts;
  }

  public ConcurrentHashMap<UUID, PendingAuthSession> pendingSessions() {
    return pendingSessions;
  }
}
