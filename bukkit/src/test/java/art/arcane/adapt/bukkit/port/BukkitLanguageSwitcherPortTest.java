package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.bukkit.command.BukkitCommandSource;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.gui.DialogPrompts;
import art.arcane.adapt.pack.screen.PackScreens;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.volmlib.util.localization.BukkitLanguageSwitcher;
import art.arcane.volmlib.util.localization.PluginLanguageService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BukkitLanguageSwitcherPortTest extends AdaptTestBase {
  private static final String[] EDIT = {"server", "edit"};

  @Test
  void aPanelClientEditsInTheMenuEditorWhileEveryoneElseKeepsTheChestEditor() {
    BukkitLanguageSwitcher chest = mock(BukkitLanguageSwitcher.class);
    ClientUiService clients = mock(ClientUiService.class);
    Player panelPlayer = player();
    Player vanillaPlayer = player();
    CommandSender console = mock(CommandSender.class);
    when(clients.has(panelPlayer.getUniqueId(), ClientProtocol.PANEL)).thenReturn(true);
    BukkitLanguageSwitcherPort port = new BukkitLanguageSwitcherPort(plugin);
    try (MockedStatic<BukkitLanguageSwitcher> registration = mockStatic(BukkitLanguageSwitcher.class);
         MockedStatic<ClientUiService> sessions = mockStatic(ClientUiService.class);
         MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      registration.when(() -> BukkitLanguageSwitcher.register(any(), any(), any(), any())).thenReturn(chest);
      sessions.when(ClientUiService::current).thenReturn(clients);
      port.open(mock(PluginLanguageService.class));

      port.command(new BukkitCommandSource(vanillaPlayer), EDIT);
      port.command(new BukkitCommandSource(panelPlayer), EDIT);
      port.command(new BukkitCommandSource(panelPlayer), new String[] {"server", "de_DE"});
      port.command(new BukkitCommandSource(console), EDIT);

      verify(chest).command(vanillaPlayer, EDIT);
      verify(chest, never()).command(eq(panelPlayer), eq(EDIT));
      verify(chest).command(eq(panelPlayer), eq(new String[] {"server", "de_DE"}));
      verify(chest).command(console, EDIT);
      tasks.verify(() -> Tasks.runEntity(any(), any(Runnable.class)));
    } finally {
      port.close();
    }
  }

  @Test
  void withPaperDialogsAVanillaClientEditsInTheMenuEditor() {
    BukkitLanguageSwitcher chest = mock(BukkitLanguageSwitcher.class);
    DialogPrompts dialogs = mock(DialogPrompts.class);
    when(dialogs.available(any())).thenReturn(true);
    Player vanillaPlayer = player();
    AdaptPorts.install(DialogPrompts.class, dialogs);
    BukkitLanguageSwitcherPort port = new BukkitLanguageSwitcherPort(plugin);
    try (MockedStatic<BukkitLanguageSwitcher> registration = mockStatic(BukkitLanguageSwitcher.class);
         MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      registration.when(() -> BukkitLanguageSwitcher.register(any(), any(), any(), any())).thenReturn(chest);
      port.open(mock(PluginLanguageService.class));

      port.command(new BukkitCommandSource(vanillaPlayer), EDIT);
      port.command(new BukkitCommandSource(vanillaPlayer), new String[] {"server", "de_DE"});

      verify(chest, never()).command(eq(vanillaPlayer), eq(EDIT));
      verify(chest).command(eq(vanillaPlayer), eq(new String[] {"server", "de_DE"}));
      tasks.verify(() -> Tasks.runEntity(any(), any(Runnable.class)));
    } finally {
      port.close();
      AdaptPorts.uninstall(DialogPrompts.class);
    }
  }

  @Test
  void deliveredPackWithAnAvailablePromptUsesTheAdaptEditor() {
    BukkitLanguageSwitcher chest = mock(BukkitLanguageSwitcher.class);
    ClientUiService clients = mock(ClientUiService.class);
    PackScreens packs = mock(PackScreens.class);
    MenuPrompts prompts = mock(MenuPrompts.class);
    Player packPlayer = player();
    Player plainPlayer = player();
    Player unavailablePlayer = player();
    when(packs.book(any())).thenAnswer(call -> {
      PlayerRef viewer = call.getArgument(0);
      return !plainPlayer.getUniqueId().equals(viewer.uuid());
    });
    when(prompts.available(any())).thenAnswer(call -> {
      PlayerRef viewer = call.getArgument(0);
      return packPlayer.getUniqueId().equals(viewer.uuid());
    });
    AdaptPorts.install(PackScreens.class, packs);
    AdaptPorts.install(MenuPrompts.class, prompts);
    BukkitLanguageSwitcherPort port = new BukkitLanguageSwitcherPort(plugin);
    try (MockedStatic<BukkitLanguageSwitcher> registration = mockStatic(BukkitLanguageSwitcher.class);
         MockedStatic<ClientUiService> sessions = mockStatic(ClientUiService.class);
         MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      registration.when(() -> BukkitLanguageSwitcher.register(any(), any(), any(), any())).thenReturn(chest);
      sessions.when(ClientUiService::current).thenReturn(clients);
      port.open(mock(PluginLanguageService.class));

      port.command(new BukkitCommandSource(packPlayer), EDIT);
      port.command(new BukkitCommandSource(plainPlayer), EDIT);
      port.command(new BukkitCommandSource(unavailablePlayer), EDIT);
      port.command(new BukkitCommandSource(packPlayer), new String[] {"server", "de_DE"});

      verify(chest, never()).command(eq(packPlayer), eq(EDIT));
      verify(chest).command(plainPlayer, EDIT);
      verify(chest).command(unavailablePlayer, EDIT);
      verify(chest).command(eq(packPlayer), eq(new String[] {"server", "de_DE"}));
      tasks.verify(() -> Tasks.runEntity(any(), any(Runnable.class)));
    } finally {
      port.close();
      AdaptPorts.uninstall(PackScreens.class);
      AdaptPorts.uninstall(MenuPrompts.class);
    }
  }

  private static Player player() {
    Player player = mock(Player.class);
    when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    when(player.getName()).thenReturn("Viewer");
    when(player.hasPermission(anyString())).thenReturn(true);
    return player;
  }
}
