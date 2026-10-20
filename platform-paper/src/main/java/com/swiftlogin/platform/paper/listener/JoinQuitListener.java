package com.swiftlogin.platform.paper.listener;

import com.swiftlogin.core.auth.AuthState;
import com.swiftlogin.platform.paper.auth.PlayerAuthCoordinator;
import com.swiftlogin.platform.paper.auth.PreLoginCache;
import com.swiftlogin.platform.paper.message.MessageService;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Listens for player join and quit events to initialize unauthenticated sessions or clean up
 * sessions, state, and reservations.
 */
public final class JoinQuitListener implements Listener {

  private final PreLoginCache preLoginCache;
  private final PlayerAuthCoordinator authCoordinator;
  private final MessageService messageService;

  public JoinQuitListener(
      PreLoginCache preLoginCache,
      PlayerAuthCoordinator authCoordinator,
      MessageService messageService) {
    this.preLoginCache = Objects.requireNonNull(preLoginCache, "preLoginCache cannot be null");
    this.authCoordinator =
        Objects.requireNonNull(authCoordinator, "authCoordinator cannot be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService cannot be null");
  }

  @EventHandler(priority = EventPriority.LOWEST)
  public void onPlayerJoin(PlayerJoinEvent event) {
    Player player = event.getPlayer();
    Optional<PreLoginCache.PreLoginSession> sessionOpt =
        preLoginCache.consume(player.getUniqueId());

    if (sessionOpt.isEmpty()) {
      player.kick(messageService.render("error.session-lost"));
      return;
    }

    PreLoginCache.PreLoginSession session = sessionOpt.get();
    AuthState state =
        session.registered() ? AuthState.UNAUTHENTICATED_REGISTERED : AuthState.UNAUTHENTICATED_NEW;
    authCoordinator.startSession(player, state);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerQuit(PlayerQuitEvent event) {
    authCoordinator.endSession(event.getPlayer());
  }
}
