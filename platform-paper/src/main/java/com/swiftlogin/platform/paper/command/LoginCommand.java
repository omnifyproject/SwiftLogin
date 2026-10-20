package com.swiftlogin.platform.paper.command;

import com.swiftlogin.api.event.AuthMethod;
import com.swiftlogin.core.account.AccountService;
import com.swiftlogin.core.account.LoginResult;
import com.swiftlogin.core.auth.AuthState;
import com.swiftlogin.core.auth.AuthStateRegistry;
import com.swiftlogin.platform.paper.auth.PlayerAuthCoordinator;
import com.swiftlogin.platform.paper.message.MessageService;
import com.swiftlogin.platform.paper.scheduler.SchedulerAdapter;
import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/** Handles player /login command execution. */
public final class LoginCommand implements CommandExecutor, TabCompleter {

  private final AccountService accountService;
  private final AuthStateRegistry authStateRegistry;
  private final PlayerAuthCoordinator coordinator;
  private final SchedulerAdapter schedulerAdapter;
  private final MessageService messageService;

  public LoginCommand(
      AccountService accountService,
      AuthStateRegistry authStateRegistry,
      PlayerAuthCoordinator coordinator,
      SchedulerAdapter schedulerAdapter,
      MessageService messageService) {
    this.accountService = Objects.requireNonNull(accountService, "accountService cannot be null");
    this.authStateRegistry =
        Objects.requireNonNull(authStateRegistry, "authStateRegistry cannot be null");
    this.coordinator = Objects.requireNonNull(coordinator, "coordinator cannot be null");
    this.schedulerAdapter =
        Objects.requireNonNull(schedulerAdapter, "schedulerAdapter cannot be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService cannot be null");
  }

  @Override
  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
    if (!(sender instanceof Player player)) {
      messageService.send(sender, "command.player-only");
      return true;
    }

    AuthState state =
        authStateRegistry.get(player.getName()).orElse(AuthState.UNAUTHENTICATED_REGISTERED);
    if (state == AuthState.AUTHENTICATED) {
      messageService.send(player, "auth.already-logged-in");
      return true;
    }
    if (state == AuthState.UNAUTHENTICATED_NEW) {
      messageService.send(player, "auth.must-register-first");
      return true;
    }

    if (!AuthCommandValidators.validateLoginArgs(args)) {
      messageService.send(player, "command.login.usage");
      return true;
    }

    char[] password = args[0].toCharArray();
    String ip = getPlayerIp(player);

    accountService
        .login(player.getName(), ip, password)
        .thenAccept(
            result ->
                schedulerAdapter.runSync(
                    () -> {
                      if (!player.isOnline()) {
                        return;
                      }
                      if (result instanceof LoginResult.Success) {
                        coordinator.setAuthenticated(player, AuthMethod.LOGIN);
                        messageService.send(player, "auth.login-success");
                      } else if (result instanceof LoginResult.NotRegistered) {
                        messageService.send(player, "auth.not-registered");
                      } else if (result instanceof LoginResult.WrongPassword) {
                        messageService.send(player, "auth.wrong-password");
                        coordinator.recordFailedAttempt(player);
                      } else if (result instanceof LoginResult.Busy) {
                        messageService.send(player, "error.busy");
                      } else {
                        messageService.send(player, "error.internal");
                      }
                    }));

    return true;
  }

  private String getPlayerIp(Player player) {
    InetSocketAddress addr = player.getAddress();
    if (addr != null && addr.getAddress() != null) {
      return addr.getAddress().getHostAddress();
    }
    return "127.0.0.1";
  }

  @Override
  public List<String> onTabComplete(
      CommandSender sender, Command command, String alias, String[] args) {
    return Collections.emptyList();
  }
}
