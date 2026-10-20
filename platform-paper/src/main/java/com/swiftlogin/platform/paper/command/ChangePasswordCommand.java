package com.swiftlogin.platform.paper.command;

import com.swiftlogin.core.account.AccountService;
import com.swiftlogin.core.account.ChangeResult;
import com.swiftlogin.core.account.PasswordIssue;
import com.swiftlogin.core.auth.AuthStateRegistry;
import com.swiftlogin.platform.paper.config.SwiftLoginConfig;
import com.swiftlogin.platform.paper.message.MessageService;
import com.swiftlogin.platform.paper.scheduler.SchedulerAdapter;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/** Handles player /changepassword command execution. */
public final class ChangePasswordCommand implements CommandExecutor, TabCompleter {

  private final AccountService accountService;
  private final AuthStateRegistry authStateRegistry;
  private final SchedulerAdapter schedulerAdapter;
  private final MessageService messageService;
  private final Supplier<SwiftLoginConfig> configSupplier;

  public ChangePasswordCommand(
      AccountService accountService,
      AuthStateRegistry authStateRegistry,
      SchedulerAdapter schedulerAdapter,
      MessageService messageService,
      Supplier<SwiftLoginConfig> configSupplier) {
    this.accountService = Objects.requireNonNull(accountService, "accountService cannot be null");
    this.authStateRegistry =
        Objects.requireNonNull(authStateRegistry, "authStateRegistry cannot be null");
    this.schedulerAdapter =
        Objects.requireNonNull(schedulerAdapter, "schedulerAdapter cannot be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService cannot be null");
    this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier cannot be null");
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

    if (!AuthCommandValidators.validateChangePasswordArgs(args)) {
      messageService.send(player, "command.changepassword.usage");
      return true;
    }

    char[] oldPassword = args[0].toCharArray();
    char[] newPassword = args[1].toCharArray();

    accountService
        .changePassword(player.getName(), oldPassword, newPassword)
        .thenAccept(
            result ->
                schedulerAdapter.runSync(
                    () -> {
                      if (!player.isOnline()) {
                        return;
                      }
                      if (result instanceof ChangeResult.Success) {
                        messageService.send(player, "auth.change-success");
                      } else if (result instanceof ChangeResult.WrongPassword) {
                        messageService.send(player, "auth.wrong-password");
                      } else if (result instanceof ChangeResult.PasswordRejected rej) {
                        sendPasswordIssue(player, rej.issue());
                      } else if (result instanceof ChangeResult.NotRegistered) {
                        messageService.send(player, "auth.not-registered");
                      } else if (result instanceof ChangeResult.Busy) {
                        messageService.send(player, "error.busy");
                      } else {
                        messageService.send(player, "error.internal");
                      }
                    }));

    return true;
  }

  private void sendPasswordIssue(Player player, PasswordIssue issue) {
    SwiftLoginConfig config = configSupplier.get();
    switch (issue) {
      case TOO_SHORT ->
          messageService.send(
              player,
              "password.too-short",
              Map.of("min", String.valueOf(config.auth().password().minLength())));
      case TOO_LONG ->
          messageService.send(
              player,
              "password.too-long",
              Map.of("max", String.valueOf(config.auth().password().maxLength())));
      case CONTAINS_WHITESPACE -> messageService.send(player, "password.whitespace");
      case SAME_AS_NAME -> messageService.send(player, "password.same-as-name");
    }
  }

  @Override
  public List<String> onTabComplete(
      CommandSender sender, Command command, String alias, String[] args) {
    return Collections.emptyList();
  }
}
