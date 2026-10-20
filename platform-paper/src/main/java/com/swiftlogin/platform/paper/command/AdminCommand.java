package com.swiftlogin.platform.paper.command;

import com.swiftlogin.api.event.AuthMethod;
import com.swiftlogin.core.account.AccountInfo;
import com.swiftlogin.core.account.AccountService;
import com.swiftlogin.core.account.AdminDeleteResult;
import com.swiftlogin.core.account.AdminSetPasswordResult;
import com.swiftlogin.core.account.PasswordIssue;
import com.swiftlogin.platform.paper.auth.PlayerAuthCoordinator;
import com.swiftlogin.platform.paper.config.SwiftLoginConfig;
import com.swiftlogin.platform.paper.message.MessageService;
import com.swiftlogin.platform.paper.scheduler.SchedulerAdapter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/** Handles /swiftlogin administrative command execution and tab completion. */
public final class AdminCommand implements CommandExecutor, TabCompleter {

  private static final List<String> SUBCOMMANDS =
      List.of("reload", "info", "unregister", "changepassword", "forcelogin");

  private final AccountService accountService;
  private final PlayerAuthCoordinator coordinator;
  private final SchedulerAdapter schedulerAdapter;
  private final MessageService messageService;
  private final Supplier<SwiftLoginConfig> configSupplier;
  private final Consumer<CommandSender> reloadHandler;

  public AdminCommand(
      AccountService accountService,
      PlayerAuthCoordinator coordinator,
      SchedulerAdapter schedulerAdapter,
      MessageService messageService,
      Supplier<SwiftLoginConfig> configSupplier,
      Consumer<CommandSender> reloadHandler) {
    this.accountService = Objects.requireNonNull(accountService, "accountService cannot be null");
    this.coordinator = Objects.requireNonNull(coordinator, "coordinator cannot be null");
    this.schedulerAdapter =
        Objects.requireNonNull(schedulerAdapter, "schedulerAdapter cannot be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService cannot be null");
    this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier cannot be null");
    this.reloadHandler = Objects.requireNonNull(reloadHandler, "reloadHandler cannot be null");
  }

  @Override
  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
    if (!sender.hasPermission("swiftlogin.admin")) {
      messageService.send(sender, "admin.no-permission");
      return true;
    }

    if (args == null || args.length == 0) {
      messageService.send(sender, "admin.usage");
      return true;
    }

    String sub = args[0].toLowerCase(Locale.ROOT);
    switch (sub) {
      case "reload" -> {
        reloadHandler.accept(sender);
        return true;
      }
      case "info" -> {
        if (args.length < 2) {
          sender.sendMessage("§cUsage: /swiftlogin info <player>");
          return true;
        }
        handleInfo(sender, args[1]);
        return true;
      }
      case "unregister" -> {
        if (args.length < 2) {
          sender.sendMessage("§cUsage: /swiftlogin unregister <player>");
          return true;
        }
        handleUnregister(sender, args[1]);
        return true;
      }
      case "changepassword" -> {
        if (args.length < 3) {
          sender.sendMessage("§cUsage: /swiftlogin changepassword <player> <newPassword>");
          return true;
        }
        handleChangePassword(sender, args[1], args[2]);
        return true;
      }
      case "forcelogin" -> {
        if (args.length < 2) {
          sender.sendMessage("§cUsage: /swiftlogin forcelogin <player>");
          return true;
        }
        handleForceLogin(sender, args[1]);
        return true;
      }
      default -> {
        messageService.send(sender, "admin.usage");
        return true;
      }
    }
  }

  private void handleInfo(CommandSender sender, String targetName) {
    accountService
        .info(targetName)
        .thenAccept(
            optInfo ->
                schedulerAdapter.runSync(
                    () -> {
                      if (optInfo.isEmpty()) {
                        messageService.send(
                            sender, "admin.player-not-found", Map.of("player", targetName));
                        return;
                      }
                      AccountInfo info = optInfo.get();
                      String regTime = Instant.ofEpochMilli(info.registeredAt()).toString();
                      String lastLogin =
                          info.lastLoginAt() != null
                              ? Instant.ofEpochMilli(info.lastLoginAt()).toString()
                              : "Never";
                      String lastIp = info.lastIp() != null ? info.lastIp() : "None";

                      messageService.send(
                          sender, "admin.info-header", Map.of("player", info.realName()));
                      messageService.send(
                          sender, "admin.info-real-name", Map.of("real_name", info.realName()));
                      messageService.send(
                          sender, "admin.info-registered-at", Map.of("registered_at", regTime));
                      messageService.send(
                          sender, "admin.info-last-login", Map.of("last_login", lastLogin));
                      messageService.send(sender, "admin.info-last-ip", Map.of("last_ip", lastIp));
                    }));
  }

  private void handleUnregister(CommandSender sender, String targetName) {
    accountService
        .adminDelete(targetName)
        .thenAccept(
            result ->
                schedulerAdapter.runSync(
                    () -> {
                      if (result instanceof AdminDeleteResult.Success) {
                        Player target = Bukkit.getPlayerExact(targetName);
                        if (target != null && target.isOnline()) {
                          coordinator.setUnauthenticatedNew(target);
                          messageService.send(target, "restriction.must-register");
                        }
                        messageService.send(
                            sender, "admin.unregister-success", Map.of("player", targetName));
                      } else if (result instanceof AdminDeleteResult.NotRegistered) {
                        messageService.send(
                            sender, "admin.player-not-found", Map.of("player", targetName));
                      } else if (result instanceof AdminDeleteResult.Busy) {
                        messageService.send(sender, "error.busy");
                      } else {
                        messageService.send(sender, "error.internal");
                      }
                    }));
  }

  private void handleChangePassword(
      CommandSender sender, String targetName, String newPasswordStr) {
    char[] newPassword = newPasswordStr.toCharArray();
    accountService
        .adminSetPassword(targetName, newPassword)
        .thenAccept(
            result ->
                schedulerAdapter.runSync(
                    () -> {
                      if (result instanceof AdminSetPasswordResult.Success) {
                        messageService.send(
                            sender, "admin.changepassword-success", Map.of("player", targetName));
                      } else if (result instanceof AdminSetPasswordResult.NotRegistered) {
                        messageService.send(
                            sender, "admin.player-not-found", Map.of("player", targetName));
                      } else if (result instanceof AdminSetPasswordResult.PasswordRejected rej) {
                        sendPasswordIssue(sender, rej.issue());
                      } else if (result instanceof AdminSetPasswordResult.Busy) {
                        messageService.send(sender, "error.busy");
                      } else {
                        messageService.send(sender, "error.internal");
                      }
                    }));
  }

  private void handleForceLogin(CommandSender sender, String targetName) {
    Player target = Bukkit.getPlayerExact(targetName);
    if (target == null || !target.isOnline()) {
      messageService.send(sender, "admin.player-not-online", Map.of("player", targetName));
      return;
    }

    coordinator.setAuthenticated(target, AuthMethod.FORCED);
    messageService.send(sender, "admin.forcelogin-success", Map.of("player", target.getName()));
    messageService.send(target, "auth.login-success");
  }

  private void sendPasswordIssue(CommandSender sender, PasswordIssue issue) {
    SwiftLoginConfig config = configSupplier.get();
    switch (issue) {
      case TOO_SHORT ->
          messageService.send(
              sender,
              "password.too-short",
              Map.of("min", String.valueOf(config.auth().password().minLength())));
      case TOO_LONG ->
          messageService.send(
              sender,
              "password.too-long",
              Map.of("max", String.valueOf(config.auth().password().maxLength())));
      case CONTAINS_WHITESPACE -> messageService.send(sender, "password.whitespace");
      case SAME_AS_NAME -> messageService.send(sender, "password.same-as-name");
    }
  }

  @Override
  public List<String> onTabComplete(
      CommandSender sender, Command command, String alias, String[] args) {
    if (!sender.hasPermission("swiftlogin.admin")) {
      return Collections.emptyList();
    }
    if (args.length == 1) {
      String prefix = args[0].toLowerCase(Locale.ROOT);
      return SUBCOMMANDS.stream().filter(sub -> sub.startsWith(prefix)).toList();
    }
    if (args.length == 2) {
      String sub = args[0].toLowerCase(Locale.ROOT);
      if (List.of("info", "unregister", "changepassword", "forcelogin").contains(sub)) {
        String prefix = args[1].toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
          if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
            matches.add(p.getName());
          }
        }
        return matches;
      }
    }
    return Collections.emptyList();
  }
}
