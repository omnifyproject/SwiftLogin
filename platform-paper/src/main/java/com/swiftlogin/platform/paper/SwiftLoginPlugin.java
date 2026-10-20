package com.swiftlogin.platform.paper;

import com.swiftlogin.api.SwiftLoginApi;
import com.swiftlogin.api.SwiftLoginProvider;
import com.swiftlogin.core.account.AccountService;
import com.swiftlogin.core.account.NameReservations;
import com.swiftlogin.core.account.NameValidator;
import com.swiftlogin.core.account.PasswordPolicy;
import com.swiftlogin.core.auth.AuthStateRegistry;
import com.swiftlogin.core.crypto.Argon2idHasher;
import com.swiftlogin.core.crypto.HashParams;
import com.swiftlogin.core.crypto.HashService;
import com.swiftlogin.core.storage.SqliteAccountRepository;
import com.swiftlogin.core.storage.StorageExecutor;
import com.swiftlogin.platform.paper.api.SwiftLoginApiImpl;
import com.swiftlogin.platform.paper.auth.FailedAttemptTracker;
import com.swiftlogin.platform.paper.auth.PlayerAuthCoordinator;
import com.swiftlogin.platform.paper.auth.PreLoginCache;
import com.swiftlogin.platform.paper.command.AdminCommand;
import com.swiftlogin.platform.paper.command.ChangePasswordCommand;
import com.swiftlogin.platform.paper.command.LoginCommand;
import com.swiftlogin.platform.paper.command.LogoutCommand;
import com.swiftlogin.platform.paper.command.RegisterCommand;
import com.swiftlogin.platform.paper.command.UnregisterCommand;
import com.swiftlogin.platform.paper.config.ConfigLoadResult;
import com.swiftlogin.platform.paper.config.ConfigLoader;
import com.swiftlogin.platform.paper.config.SwiftLoginConfig;
import com.swiftlogin.platform.paper.guard.FailClosedGuard;
import com.swiftlogin.platform.paper.guard.RuntimeRequirements;
import com.swiftlogin.platform.paper.listener.CommandGate;
import com.swiftlogin.platform.paper.listener.JoinQuitListener;
import com.swiftlogin.platform.paper.listener.PreLoginListener;
import com.swiftlogin.platform.paper.listener.RestrictionListener;
import com.swiftlogin.platform.paper.logging.CommandLogFilter;
import com.swiftlogin.platform.paper.message.MessageCatalog;
import com.swiftlogin.platform.paper.message.MessageService;
import com.swiftlogin.platform.paper.scheduler.BukkitSchedulerAdapter;
import com.swiftlogin.platform.paper.scheduler.SchedulerAdapter;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class SwiftLoginPlugin extends JavaPlugin {

  private SwiftLoginApi api;

  private SchedulerAdapter schedulerAdapter;
  private SwiftLoginConfig config;
  private ConfigLoadResult configLoadResult;
  private MessageCatalog messageCatalog;
  private MessageService messageService;
  private AuthStateRegistry authStateRegistry;
  private CommandGate commandGate;
  private RestrictionListener restrictionListener;
  private SqliteAccountRepository accountRepository;
  private StorageExecutor storageExecutor;
  private HashService hashService;
  private AccountService accountService;
  private FailedAttemptTracker failedAttemptTracker;
  private NameReservations nameReservations;
  private PreLoginCache preLoginCache;
  private PreLoginListener preLoginListener;
  private JoinQuitListener joinQuitListener;
  private PlayerAuthCoordinator coordinator;
  private CommandLogFilter commandLogFilter;
  private Clock clock;
  private boolean guardInstalled;

  @Override
  public void onEnable() {
    ServerInfo serverInfo = ServerInfo.detect(Bukkit.getBukkitVersion());
    if (!serverInfo.paper()) {
      getLogger()
          .severe(
              "SwiftLogin requires a Paper server (or Paper fork). Spigot and CraftBukkit are not supported. Disabling plugin.");
      getServer().getPluginManager().disablePlugin(this);
      return;
    }

    this.schedulerAdapter = new BukkitSchedulerAdapter(this);

    try {
      List<String> missingClasses = RuntimeRequirements.check(getLogger());
      if (!missingClasses.isEmpty()) {
        installFailClosedGuard(
            "Missing required runtime classes: " + String.join(", ", missingClasses));
        return;
      }

      copyBundledLanguageFiles();

      saveDefaultConfig();

      File langDir = new File(getDataFolder(), "lang");
      Predicate<String> languageExists =
          lang -> {
            File file = new File(langDir, lang + ".yml");
            return file.exists() || getResource("lang/" + lang + ".yml") != null;
          };

      this.configLoadResult = ConfigLoader.load(getConfig(), languageExists);
      for (String warning : configLoadResult.warnings()) {
        getLogger().warning(warning);
      }

      if (!configLoadResult.isValid()) {
        for (String error : configLoadResult.errors()) {
          getLogger().severe("Config validation error: " + error);
        }
        installFailClosedGuard(
            "Invalid configuration (" + configLoadResult.errors().size() + " errors)");
        return;
      }

      this.config = configLoadResult.config().orElse(null);

      String activeLanguage = config != null ? config.language() : ConfigLoader.DEFAULT_LANGUAGE;
      this.messageCatalog =
          MessageCatalog.load(langDir, activeLanguage, this::getResource, getLogger()::warning);
      this.messageService = new MessageService(messageCatalog);

      // Core authentication state & restriction initialization
      this.clock = Clock.systemUTC();
      this.authStateRegistry = new AuthStateRegistry();
      this.commandGate =
          new CommandGate(config != null ? config.auth().extraAllowedCommands() : List.of());
      this.restrictionListener =
          new RestrictionListener(
              authStateRegistry, commandGate, messageService, schedulerAdapter, clock);
      getServer().getPluginManager().registerEvents(restrictionListener, this);

      // Storage, hashing, and core account service initialization
      File storageFile = new File(getDataFolder(), config.storage().sqliteFile());
      this.accountRepository = new SqliteAccountRepository(storageFile.toPath());
      this.storageExecutor = new StorageExecutor(accountRepository);

      int memoryKib = config.hashing().memoryKib();
      int iterations = config.hashing().iterations();
      int parallelism = config.hashing().parallelism();
      int configuredThreads = config.hashing().threads();
      int queueSize = config.hashing().queueSize();
      HashParams hashParams = new HashParams(memoryKib, iterations, parallelism, 16, 32);
      Argon2idHasher hasher = new Argon2idHasher(hashParams);
      this.hashService = new HashService(hasher, configuredThreads, queueSize);

      NameValidator nameValidator = new NameValidator(config.auth().namePattern());
      PasswordPolicy passwordPolicy =
          new PasswordPolicy(
              config.auth().password().minLength(), config.auth().password().maxLength());
      this.accountService =
          new AccountService(
              accountRepository,
              storageExecutor,
              hashService,
              nameValidator,
              passwordPolicy,
              clock,
              config.privacy().storeIp());

      // Command log filtering for password confidentiality
      this.commandLogFilter = CommandLogFilter.install();

      this.failedAttemptTracker = new FailedAttemptTracker();
      this.nameReservations = new NameReservations();
      this.preLoginCache = new PreLoginCache(clock);

      this.coordinator =
          new PlayerAuthCoordinator(
              authStateRegistry,
              nameReservations,
              failedAttemptTracker,
              schedulerAdapter,
              messageService,
              () -> this.config,
              clock);

      this.preLoginListener =
          new PreLoginListener(
              accountService,
              nameReservations,
              preLoginCache,
              messageService,
              () -> this.config,
              getLogger());
      getServer().getPluginManager().registerEvents(preLoginListener, this);

      this.joinQuitListener = new JoinQuitListener(preLoginCache, coordinator, messageService);
      getServer().getPluginManager().registerEvents(joinQuitListener, this);

      // Register player and admin commands
      RegisterCommand regCmd =
          new RegisterCommand(
              accountService,
              authStateRegistry,
              coordinator,
              schedulerAdapter,
              messageService,
              () -> this.config);
      getCommand("register").setExecutor(regCmd);
      getCommand("register").setTabCompleter(regCmd);

      LoginCommand loginCmd =
          new LoginCommand(
              accountService, authStateRegistry, coordinator, schedulerAdapter, messageService);
      getCommand("login").setExecutor(loginCmd);
      getCommand("login").setTabCompleter(loginCmd);

      LogoutCommand logoutCmd = new LogoutCommand(authStateRegistry, coordinator, messageService);
      getCommand("logout").setExecutor(logoutCmd);
      getCommand("logout").setTabCompleter(logoutCmd);

      ChangePasswordCommand changeCmd =
          new ChangePasswordCommand(
              accountService,
              authStateRegistry,
              schedulerAdapter,
              messageService,
              () -> this.config);
      getCommand("changepassword").setExecutor(changeCmd);
      getCommand("changepassword").setTabCompleter(changeCmd);

      UnregisterCommand unregCmd =
          new UnregisterCommand(
              accountService, authStateRegistry, coordinator, schedulerAdapter, messageService);
      getCommand("unregister").setExecutor(unregCmd);
      getCommand("unregister").setTabCompleter(unregCmd);

      AdminCommand adminCmd =
          new AdminCommand(
              accountService,
              coordinator,
              schedulerAdapter,
              messageService,
              () -> this.config,
              this::reloadConfiguration);
      getCommand("swiftlogin").setExecutor(adminCmd);
      getCommand("swiftlogin").setTabCompleter(adminCmd);

      // Register public API
      this.api = new SwiftLoginApiImpl(authStateRegistry, accountService);
      SwiftLoginProvider.register(api);
      getServer()
          .getServicesManager()
          .register(SwiftLoginApi.class, api, this, ServicePriority.Normal);

      // Kick any players already online (e.g. after /reload or plugin manager)
      int onlineCount = getServer().getOnlinePlayers().size();
      if (onlineCount > 0) {
        Component reloadKickMessage = messageService.render("error.reload");
        for (Player onlinePlayer : getServer().getOnlinePlayers()) {
          onlinePlayer.kick(reloadKickMessage);
        }
        getLogger().warning("Kicked " + onlineCount + " online player(s) during plugin startup.");
      }

      // Startup complete
      getLogger()
          .info(
              "SwiftLogin "
                  + getDescription().getVersion()
                  + " enabled on "
                  + Bukkit.getVersion()
                  + ", Java "
                  + serverInfo.javaFeatureVersion());

    } catch (Throwable t) {
      getLogger()
          .log(Level.SEVERE, "Failed to initialize SwiftLogin. Entering fail-closed mode.", t);
      installFailClosedGuard("Unexpected initialization failure: " + t.getMessage());
    }
  }

  @Override
  public void onDisable() {
    SwiftLoginProvider.unregister();
    try {
      getServer().getServicesManager().unregisterAll(this);
    } catch (Throwable ignored) {
    }
    if (commandLogFilter != null) {
      CommandLogFilter.uninstall(commandLogFilter);
      commandLogFilter = null;
    }
    if (coordinator != null) {
      coordinator.shutdown();
    }
    if (schedulerAdapter != null) {
      schedulerAdapter.cancelAll();
    }
    if (hashService != null) {
      hashService.close();
    }
    if (storageExecutor != null) {
      storageExecutor.close();
    }
    if (nameReservations != null) {
      nameReservations.clear();
    }
    if (preLoginCache != null) {
      preLoginCache.clear();
    }
  }

  public void reloadConfiguration(CommandSender sender) {
    reloadConfig();
    File langDir = new File(getDataFolder(), "lang");
    Predicate<String> languageExists =
        lang -> {
          File file = new File(langDir, lang + ".yml");
          return file.exists() || getResource("lang/" + lang + ".yml") != null;
        };

    ConfigLoadResult loadResult = ConfigLoader.load(getConfig(), languageExists);
    if (!loadResult.isValid()) {
      for (String err : loadResult.errors()) {
        sender.sendMessage("§cConfig error: " + err);
      }
      return;
    }

    SwiftLoginConfig previousConfig = this.config;
    SwiftLoginConfig newConfig = loadResult.config().orElse(null);
    if (newConfig == null) {
      sender.sendMessage("§cFailed to load configuration.");
      return;
    }

    List<String> restartNeeded = new ArrayList<>();
    if (previousConfig != null) {
      if (!previousConfig.hashing().equals(newConfig.hashing())) {
        restartNeeded.add("hashing");
      }
      if (!previousConfig.storage().equals(newConfig.storage())) {
        restartNeeded.add("storage");
      }
      if (!previousConfig.privacy().equals(newConfig.privacy())) {
        restartNeeded.add("privacy");
      }
    }

    this.config = newConfig;
    this.configLoadResult = loadResult;
    this.messageCatalog =
        MessageCatalog.load(langDir, newConfig.language(), this::getResource, getLogger()::warning);
    this.messageService = new MessageService(messageCatalog);

    this.commandGate = new CommandGate(newConfig.auth().extraAllowedCommands());
    if (restrictionListener != null) {
      restrictionListener.updateCommandGate(commandGate);
    }

    messageService.send(sender, "admin.reload-success");
    if (!restartNeeded.isEmpty()) {
      messageService.send(
          sender,
          "admin.reload-restart-needed",
          Map.of("sections", String.join(", ", restartNeeded)));
    }
  }

  private void installFailClosedGuard(String reason) {
    if (guardInstalled) {
      return;
    }
    guardInstalled = true;
    SwiftLoginProvider.unregister();
    try {
      getServer().getServicesManager().unregisterAll(this);
    } catch (Throwable ignored) {
    }
    getLogger()
        .severe("SwiftLogin is operating in FAIL-CLOSED guard mode. All logins will be refused.");
    getLogger().severe("Guard reason: " + reason);

    FailClosedGuard guard = new FailClosedGuard(messageService);
    getServer().getPluginManager().registerEvents(guard, this);

    if (schedulerAdapter != null) {
      schedulerAdapter.runSync(
          () -> {
            Component kickMessage = guard.getUnavailableMessage();
            for (Player player : getServer().getOnlinePlayers()) {
              player.kick(kickMessage);
            }
          });
    }
  }

  private void copyBundledLanguageFiles() {
    File langDir = new File(getDataFolder(), "lang");
    if (!langDir.exists() && !langDir.mkdirs()) {
      getLogger().warning("Failed to create language directory: " + langDir.getPath());
    }
    copyIfAbsent("lang/en.yml", new File(langDir, "en.yml"));
    copyIfAbsent("lang/id.yml", new File(langDir, "id.yml"));
  }

  private void copyIfAbsent(String resourcePath, File targetFile) {
    if (targetFile.exists()) {
      return;
    }
    try (InputStream in = getResource(resourcePath)) {
      if (in == null) {
        getLogger().warning("Bundled resource not found: " + resourcePath);
        return;
      }
      Files.copy(in, targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException e) {
      getLogger()
          .warning(
              "Could not copy "
                  + resourcePath
                  + " to "
                  + targetFile.getPath()
                  + ": "
                  + e.getMessage());
    }
  }

  public boolean isGuardInstalled() {
    return guardInstalled;
  }

  public SchedulerAdapter getSchedulerAdapter() {
    return schedulerAdapter;
  }

  public SwiftLoginConfig getConfiguration() {
    return config;
  }

  public ConfigLoadResult getConfigLoadResult() {
    return configLoadResult;
  }

  public MessageCatalog getMessageCatalog() {
    return messageCatalog;
  }

  public MessageService getMessageService() {
    return messageService;
  }

  public AuthStateRegistry getAuthStateRegistry() {
    return authStateRegistry;
  }

  public CommandGate getCommandGate() {
    return commandGate;
  }

  public RestrictionListener getRestrictionListener() {
    return restrictionListener;
  }

  public Clock getClock() {
    return clock;
  }

  public AccountService getAccountService() {
    return accountService;
  }

  public PlayerAuthCoordinator getCoordinator() {
    return coordinator;
  }

  public FailedAttemptTracker getFailedAttemptTracker() {
    return failedAttemptTracker;
  }

  public HashService getHashService() {
    return hashService;
  }

  public StorageExecutor getStorageExecutor() {
    return storageExecutor;
  }

  public SqliteAccountRepository getAccountRepository() {
    return accountRepository;
  }

  public NameReservations getNameReservations() {
    return nameReservations;
  }

  public PreLoginCache getPreLoginCache() {
    return preLoginCache;
  }

  public PreLoginListener getPreLoginListener() {
    return preLoginListener;
  }

  public JoinQuitListener getJoinQuitListener() {
    return joinQuitListener;
  }

  public CommandLogFilter getCommandLogFilter() {
    return commandLogFilter;
  }

  public SwiftLoginApi getApi() {
    return api;
  }
}
