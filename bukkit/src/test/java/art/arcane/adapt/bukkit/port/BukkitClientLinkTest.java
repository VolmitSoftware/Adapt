package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestVersion;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.client.link.ClientSessions;
import art.arcane.adapt.client.protocol.ClientCapability;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.FrameFragments;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.FxFrameCodec;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.fx.MarkFrames;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.messaging.Messenger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BukkitClientLinkTest {
  @BeforeAll
  static void menuTypes() {
    TestVersion.mockMenuRegistry();
  }

  @Test
  void aFullSizeFrameFitsTheFragmentCapUnderTheSmallestLimit() throws Exception {
    assertThat(FrameFragments.split(new byte[FrameLimits.MAX_S2C_BYTES], FrameLimits.MAX_C2S_PAYLOAD_BYTES))
        .hasSizeLessThanOrEqualTo(FrameLimits.MAX_FRAGMENTS);
  }

  @Test
  void displayFallbackTracksNegotiatedCuesAndTheOpenChannel() {
    UUID id = UUID.randomUUID();
    Plugin plugin = mock(Plugin.class);
    Server server = mock(Server.class);
    Player player = mock(Player.class);
    PlayerRef viewer = mock(PlayerRef.class);
    ClientSessions sessions = mock(ClientSessions.class);
    when(plugin.getServer()).thenReturn(server);
    when(server.getMessenger()).thenReturn(mock(Messenger.class));
    when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
    when(server.getPlayer(id)).thenReturn(player);
    when(player.isOnline()).thenReturn(true);
    when(viewer.uuid()).thenReturn(id);
    try (MockedStatic<ClientUiService> ui = mockStatic(ClientUiService.class)) {
      ui.when(ClientUiService::activeSessions).thenReturn(sessions);
      BukkitClientLink.install(plugin);
      ClientFeatures features = AdaptPorts.get(ClientFeatures.class, ClientFeatures.NONE);
      assertThat(features.renders(viewer, ClientFeature.FX_CUES)).isFalse();
      when(sessions.has(id, FidelityProtocol.FX_CUES)).thenReturn(true);
      assertThat(features.renders(viewer, ClientFeature.FX_CUES)).isFalse();
      when(player.getListeningPluginChannels()).thenReturn(Set.of(FidelityProtocol.FX_CHANNEL));
      assertThat(features.renders(viewer, ClientFeature.FX_CUES)).isTrue();
      assertThat(features.renders(viewer, ClientFeature.MOTION)).isFalse();
      when(sessions.has(id, FidelityProtocol.FX_CUES)).thenReturn(false);
      assertThat(features.renders(viewer, ClientFeature.FX_CUES)).isFalse();
    } finally {
      BukkitClientLink.uninstall();
    }
    assertThat(AdaptPorts.isInstalled(ClientFeatures.class)).isFalse();
  }

  @Test
  void aNativeStationSendsItsExactHeaderOnTheExistingFxChannelWithoutWorldUi() throws Exception {
    UUID id = UUID.randomUUID();
    Plugin plugin = mock(Plugin.class);
    Server server = mock(Server.class);
    Player player = mock(Player.class);
    PlayerRef viewer = mock(PlayerRef.class);
    ClientSessions sessions = mock(ClientSessions.class);
    World world = mock(World.class);
    InventoryView anvil = mock(InventoryView.class);
    when(plugin.getServer()).thenReturn(server);
    when(plugin.isEnabled()).thenReturn(true);
    when(server.getMessenger()).thenReturn(mock(Messenger.class));
    when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
    when(server.getPlayer(id)).thenReturn(player);
    when(player.getUniqueId()).thenReturn(id);
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(world);
    when(player.getOpenInventory()).thenReturn(anvil);
    when(player.getListeningPluginChannels()).thenReturn(Set.of(FidelityProtocol.FX_CHANNEL));
    when(viewer.uuid()).thenReturn(id);
    when(viewer.unwrap()).thenReturn(player);
    when(anvil.getType()).thenReturn(InventoryType.ANVIL);
    int mask = ClientProtocol.SKINS | FidelityProtocol.FX_CUES;
    when(sessions.capability(id)).thenReturn(Optional.of(new ClientCapability(15, mask)));
    when(sessions.has(id, FidelityProtocol.FX_CUES)).thenReturn(true);
    FxArgs args = FxArgs.builder().id(HudWidgets.ICON_ID, Id.minecraft("anvil"))
        .text(HudWidgets.KIT, "kinetics").number(HudWidgets.VALUE, 7.25D).build();

    try (MockedStatic<ClientUiService> ui = mockStatic(ClientUiService.class);
         MockedStatic<Tasks> scheduler = mockStatic(Tasks.class);
         MockedStatic<J> bukkitScheduler = mockStatic(J.class)) {
      ui.when(ClientUiService::activeSessions).thenReturn(sessions);
      scheduler.when(() -> Tasks.isOwnedByCurrentRegion(viewer)).thenReturn(true);
      bukkitScheduler.when(() -> J.isOwnedByCurrentRegion(player)).thenReturn(true);
      BukkitClientLink.install(plugin);
      ScreenPort screen = AdaptPorts.get(ScreenPort.class, ScreenPort.NONE);
      assertThat(AdaptPorts.get(MarkPort.class, MarkPort.NONE)).isSameAs(MarkFrames.INSTANCE);

      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isTrue();
      assertThat(screen.renders(viewer)).isFalse();

      ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
      verify(player).sendPluginMessage(eq(plugin), eq(FidelityProtocol.FX_CHANNEL), payload.capture());
      FxFrame.Hud header = (FxFrame.Hud) FxFrameCodec.decode(payload.getValue());
      assertThat(header.widget()).isEqualTo(HudWidgets.MENU_HEADER);
      assertThat(header.args().id(HudWidgets.ICON_ID, null)).isEqualTo(Id.minecraft("anvil"));
      assertThat(header.args().text(HudWidgets.KIT, "")).isEqualTo("kinetics");
      assertThat(header.args().number(HudWidgets.VALUE, 0D)).isEqualTo(7.25D);

      when(sessions.capability(id)).thenReturn(Optional.of(new ClientCapability(14, mask)));
      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isFalse();
      when(sessions.capability(id)).thenReturn(Optional.empty());
      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isFalse();
      when(sessions.capability(id)).thenReturn(Optional.of(new ClientCapability(15, FidelityProtocol.FX_CUES)));
      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isFalse();
      when(sessions.capability(id)).thenReturn(Optional.of(new ClientCapability(15, mask)));
      when(player.getListeningPluginChannels()).thenReturn(Set.of());
      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isFalse();
      when(player.getListeningPluginChannels()).thenReturn(Set.of(FidelityProtocol.FX_CHANNEL));
      assertThat(screen.hud(viewer, HudWidgets.DETECTION, args)).isFalse();

      InventoryView plain = mock(InventoryView.class);
      when(plain.getType()).thenReturn(InventoryType.CHEST);
      when(player.getOpenInventory()).thenReturn(plain);
      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isFalse();
      verify(player).sendPluginMessage(eq(plugin), eq(FidelityProtocol.FX_CHANNEL), any());

      InventoryView grindstone = mock(InventoryView.class);
      when(grindstone.getType()).thenReturn(InventoryType.GRINDSTONE);
      when(grindstone.getPlayer()).thenReturn(player);
      when(player.getOpenInventory()).thenReturn(grindstone);
      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isTrue();

      BukkitClientLink link = (BukkitClientLink) screen;
      when(anvil.getPlayer()).thenReturn(player);
      link.on(new InventoryCloseEvent(anvil));
      link.on(new PlayerChangedWorldEvent(player, mock(World.class)));
      verify(player, times(2)).sendPluginMessage(eq(plugin), eq(FidelityProtocol.FX_CHANNEL), any());
      link.on(new InventoryCloseEvent(grindstone));
      link.on(new InventoryCloseEvent(grindstone));
      ArgumentCaptor<byte[]> all = ArgumentCaptor.forClass(byte[].class);
      verify(player, times(3)).sendPluginMessage(eq(plugin), eq(FidelityProtocol.FX_CHANNEL), all.capture());
      assertThat(FxFrameCodec.decode(all.getAllValues().getLast()))
          .isEqualTo(new FxFrame.HudClear(HudWidgets.MENU_HEADER, null));

      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isTrue();
      link.on(new PlayerChangedWorldEvent(player, world));
      verify(player, times(5)).sendPluginMessage(eq(plugin), eq(FidelityProtocol.FX_CHANNEL), any());

      assertThat(screen.hud(viewer, HudWidgets.MENU_HEADER, args)).isTrue();
      BukkitClientLink.uninstall();
      assertThat(AdaptPorts.get(MarkPort.class, MarkPort.NONE)).isSameAs(MarkPort.NONE);
      ArgumentCaptor<byte[]> shutdown = ArgumentCaptor.forClass(byte[].class);
      verify(player, times(7)).sendPluginMessage(eq(plugin), eq(FidelityProtocol.FX_CHANNEL), shutdown.capture());
      assertThat(FxFrameCodec.decode(shutdown.getAllValues().getLast()))
          .isEqualTo(new FxFrame.HudClear(HudWidgets.MENU_HEADER, null));
      assertThat(player.getOpenInventory()).isSameAs(grindstone);

      BukkitClientLink.install(plugin);
      ScreenPort draining = AdaptPorts.get(ScreenPort.class, ScreenPort.NONE);
      assertThat(draining.hud(viewer, HudWidgets.MENU_HEADER, args)).isTrue();
      AtomicReference<Runnable> delayed = new AtomicReference<>();
      bukkitScheduler.when(() -> J.isOwnedByCurrentRegion(player)).thenReturn(false);
      bukkitScheduler.when(() -> J.runEntity(eq(player), any(Runnable.class), any(Runnable.class)))
          .thenAnswer(call -> {
            delayed.set(call.getArgument(1));
            return true;
          });
      assertThat(BukkitClientLink.drainStationHeaders(1L)).isFalse();
      assertThat(draining.hud(viewer, HudWidgets.MENU_HEADER, args)).isFalse();
      BukkitClientLink.uninstall();

      BukkitClientLink.install(plugin);
      ScreenPort reloaded = AdaptPorts.get(ScreenPort.class, ScreenPort.NONE);
      assertThat(reloaded.hud(viewer, HudWidgets.MENU_HEADER, args)).isTrue();
      delayed.get().run();
      verify(player, times(9)).sendPluginMessage(eq(plugin), eq(FidelityProtocol.FX_CHANNEL), any());
      bukkitScheduler.when(() -> J.isOwnedByCurrentRegion(player)).thenReturn(true);
      BukkitClientLink.uninstall();
    } finally {
      BukkitClientLink.uninstall();
    }
  }
}
