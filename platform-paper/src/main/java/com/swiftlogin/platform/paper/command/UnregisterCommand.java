package com.swiftlogin.platform.paper.command;

import com.swiftlogin.core.account.AccountService;
import com.swiftlogin.core.account.UnregisterResult;
import com.swiftlogin.core.auth.AuthStateRegistry;
import com.swiftlogin.platform.paper.auth.PlayerAuthCoordinator;
import com.swiftlogin.platform.paper.message.MessageService;
import com.swiftlogin.platform.paper.scheduler.SchedulerAdapter;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/** Handles player /unregister command execution. */
public final class UnregisterCommand implements CommandExecutor, TabCompleter {

  private final AccountService accountService;
  private final AuthStateRegistry authStateRegistry;
  private final PlayerAuthCoordinator coordinator;
  private final SchedulerAdapter schedulerAdapter;
  private final MessageService messageService;

  public UnregisterCommand(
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

    if (!authStateRegistry.isAuthenticated(player.getName())) {
      messageService.send(player, "auth.not-logged-in");
      return true;
    }

    if (!AuthCommandValidators.validateUnregisterArgs(args)) {
      messageService.send(player, "command.unregister.usage");
      return true;
    }

    char[] password = args[0].toCharArray();

    accountService
        .unregister(player.getName(), password)
        .thenAccept(
            result ->
                schedulerAdapter.runSync(
                    () -> {
                      if (!player.isOnline()) {
                        return;
                      }
                      if (result instanceof UnregisterResult.Success) {
                        coordinator.setUnauthenticatedNew(player);
                        messageService.send(player, "auth.unregister-success");
                        messageService.send(player, "restriction.must-register");
                      } else if (result instanceof UnregisterResult.WrongPassword) {
                        messageService.send(player, "auth.wrong-password");
                      } else if (result instanceof UnregisterResult.NotRegistered) {
                        messageService.send(player, "auth.not-registered");
                      } else if (result instanceof UnregisterResult.Busy) {
                        messageService.send(player, "error.busy");
                      } else {
                        messageService.send(player, "error.internal");
                      }
                    }));

    return true;
  }

  @Override
  public List<String> onTabComplete(
      CommandSender sender, Command command, String alias, String[] args) {
    return Collections.emptyList();
  }
}
