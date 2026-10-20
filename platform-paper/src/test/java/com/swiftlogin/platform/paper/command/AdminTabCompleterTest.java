package com.swiftlogin.platform.paper.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class AdminTabCompleterTest {

  private static final List<String> ALL_ONLINE = List.of("Steve", "Alex", "Bob", "stephanie");
  private static final List<String> UNAUTHENTICATED = List.of("Steve", "stephanie");

  @Test
  void completesSubcommandsSortedAndPrefixMatched() {
    List<String> all = AdminTabCompleter.complete(new String[] {""}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("changepassword", "forcelogin", "info", "reload", "unregister"), all);

    List<String> re = AdminTabCompleter.complete(new String[] {"re"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("reload"), re);

    List<String> c = AdminTabCompleter.complete(new String[] {"c"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("changepassword"), c);

    List<String> f = AdminTabCompleter.complete(new String[] {"for"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("forcelogin"), f);

    List<String> none =
        AdminTabCompleter.complete(new String[] {"xyz"}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(none.isEmpty());
  }

  @Test
  void matchesCaseInsensitively() {
    List<String> uppercaseSub =
        AdminTabCompleter.complete(new String[] {"RE"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("reload"), uppercaseSub);

    List<String> uppercasePlayer =
        AdminTabCompleter.complete(new String[] {"INFO", "ST"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("stephanie", "Steve"), uppercasePlayer);

    List<String> mixedCase =
        AdminTabCompleter.complete(
            new String[] {"ChangePassword", "al"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("Alex"), mixedCase);
  }

  @Test
  void completesSecondArgumentForPlayerSubcommands() {
    List<String> info =
        AdminTabCompleter.complete(new String[] {"info", ""}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("Alex", "Bob", "stephanie", "Steve"), info);

    List<String> unregister =
        AdminTabCompleter.complete(new String[] {"unregister", "B"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("Bob"), unregister);

    List<String> changePassword =
        AdminTabCompleter.complete(
            new String[] {"changepassword", "s"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("stephanie", "Steve"), changePassword);
  }

  @Test
  void completesForceloginOnlyForUnauthenticatedPlayers() {
    List<String> forcelogin =
        AdminTabCompleter.complete(new String[] {"forcelogin", ""}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("stephanie", "Steve"), forcelogin);

    List<String> forceloginPrefix =
        AdminTabCompleter.complete(
            new String[] {"forcelogin", "stev"}, ALL_ONLINE, UNAUTHENTICATED);
    assertEquals(List.of("Steve"), forceloginPrefix);

    List<String> forceloginAuth =
        AdminTabCompleter.complete(
            new String[] {"forcelogin", "Alex"}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(forceloginAuth.isEmpty());
  }

  @Test
  void reloadSubcommandHasNoFurtherArguments() {
    List<String> reloadArg2 =
        AdminTabCompleter.complete(new String[] {"reload", ""}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(reloadArg2.isEmpty());

    List<String> reloadArg2Text =
        AdminTabCompleter.complete(new String[] {"reload", "Steve"}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(reloadArg2Text.isEmpty());
  }

  @Test
  void laterArgumentsAndPasswordsReturnEmptyList() {
    List<String> passwordArg =
        AdminTabCompleter.complete(
            new String[] {"changepassword", "Steve", ""}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(passwordArg.isEmpty());

    List<String> passwordArgText =
        AdminTabCompleter.complete(
            new String[] {"changepassword", "Steve", "myPassword"}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(passwordArgText.isEmpty());

    List<String> extraArg =
        AdminTabCompleter.complete(
            new String[] {"info", "Steve", "extra"}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(extraArg.isEmpty());
  }

  @Test
  void returnsEmptyListWithoutPermission() {
    List<String> sub =
        AdminTabCompleter.complete(false, new String[] {""}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(sub.isEmpty());

    List<String> info =
        AdminTabCompleter.complete(false, new String[] {"info", ""}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(info.isEmpty());

    List<String> reload =
        AdminTabCompleter.complete(false, new String[] {"reload"}, ALL_ONLINE, UNAUTHENTICATED);
    assertTrue(reload.isEmpty());
  }

  @Test
  void handlesNullEmptyAndUnknownInputs() {
    assertTrue(AdminTabCompleter.complete(true, null, ALL_ONLINE, UNAUTHENTICATED).isEmpty());
    assertTrue(
        AdminTabCompleter.complete(true, new String[0], ALL_ONLINE, UNAUTHENTICATED).isEmpty());
    assertTrue(AdminTabCompleter.complete(true, new String[] {"info", ""}, null, null).isEmpty());
    assertTrue(
        AdminTabCompleter.complete(
                true, new String[] {"unknownsub", ""}, ALL_ONLINE, UNAUTHENTICATED)
            .isEmpty());
  }
}
