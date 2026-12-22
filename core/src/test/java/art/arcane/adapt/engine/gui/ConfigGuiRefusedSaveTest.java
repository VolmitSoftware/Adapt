package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.ClientHudPort;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.client.server.hud.RecordingHudPort;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.notification.HudPort;
import art.arcane.adapt.engine.notification.HudSegment;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.pack.hud.HudPlacement;
import art.arcane.adapt.pack.hud.PackHudPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * A toggle clicked while adapt.toml does not parse is refused, and the admin is told why, with the line the parser
 * stopped at, on the notice path of the window they clicked in: the action bar of a chest, the HUD line of a pack page
 * and the HUD frame of the client mod's panel.
 */
class ConfigGuiRefusedSaveTest extends AdaptTestBase {
  private static final String NOTICE = "adapt:notice";

  private final RecordingHudPort platformPort = new RecordingHudPort();
  private final RecordingHudLink link = new RecordingHudLink();
  private AdaptConfig previousConfig;
  private PlayerRef admin;
  private File adaptToml;
  private String broken;
  private int brokenLine;

  @BeforeEach
  void openOnABrokenAdaptToml() throws Exception {
    Field configField = field(AdaptConfig.class, "config");
    previousConfig = (AdaptConfig) configField.get(null);
    AdaptConfig live = new AdaptConfig();
    configField.set(null, live);
    String original = TomlCodec.toToml(live, "core-config");
    broken = original + "\n[unterminated\n";
    brokenLine = (int) broken.lines().count();
    adaptToml = new File(dataFolder, "adapt.toml");
    Files.writeString(adaptToml.toPath(), broken, StandardCharsets.UTF_8);

    admin = mock(PlayerRef.class, Answers.RETURNS_MOCKS);
    lenient().when(admin.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(admin.isOp()).thenReturn(true);
    lenient().when(admin.isOnline()).thenReturn(true);
    lenient().when(core.getPlatform().host().items()).thenReturn(mock(ItemOps.class, Answers.RETURNS_MOCKS));
    MenuHost menus = core.getPlatform().menus();
    lenient().when(menus.open(any(PlayerRef.class), any(ChestMenu.class))).thenReturn(mock(MenuSession.class));

    AdaptPorts.install(HudPort.class, platformPort);
    ClientHud.install(link);
    AdaptHud.start();
  }

  @AfterEach
  void restore() throws Exception {
    AdaptHud.stop();
    ClientHud.uninstall();
    AdaptPorts.uninstall(HudPort.class);
    field(AdaptConfig.class, "config").set(null, previousConfig);
  }

  @Test
  void aChestViewerReadsTheParseErrorOnTheActionBar() throws Exception {
    clickMetricsToggle();

    assertThat(platformPort.published()).extracting(HudSegment::purpose).containsExactly(NOTICE);
    assertThat(MarkupPort.current().plain(platformPort.published().get(0).text()))
        .isEqualTo("adapt.toml does not parse: Invalid key on line " + brokenLine + ": ［unterminated");
    assertThat(link.frames()).isEmpty();
    assertUnsaved();
  }

  @Test
  void aPackViewerReadsTheParseErrorOnThePackHud() throws Exception {
    List<String> sent = new ArrayList<>();
    PackHudPort packHud = new PackHudPort(platformPort, (PlayerRef viewer) -> viewer.uuid().equals(admin.uuid()),
        (PlayerRef viewer) -> HudPlacement.HOTBAR, (PlayerRef viewer) -> PageTone.LIGHT, (String spriteId) -> null,
        (String legacy) -> MarkupPort.current().normalize(legacy), (int level) -> "Lv " + level, System::currentTimeMillis,
        (PlayerRef viewer, Runnable task, int delayTicks, Runnable retired) -> true,
        (PlayerRef viewer, String markup) -> sent.add(markup));
    field(AdaptHud.class, "pack").set(null, packHud);
    field(AdaptHud.class, "bar").set(null, new ClientHudPort(packHud));

    clickMetricsToggle();

    assertThat(sent).hasSize(1);
    assertNamesTheParseError(MarkupPort.current().plain(sent.get(0)));
    assertThat(platformPort.published()).isEmpty();
    assertThat(link.frames()).isEmpty();
    assertUnsaved();
  }

  @Test
  void aClientModViewerGetsTheParseErrorAsAHudNotice() throws Exception {
    link.grant(admin.uuid(), ClientProtocol.HUD);

    clickMetricsToggle();

    assertThat(link.frames()).singleElement().isInstanceOfSatisfying(ServerFrame.HudPublish.class,
        (ServerFrame.HudPublish frame) -> {
          assertThat(frame.purpose()).isEqualTo(NOTICE);
          assertNamesTheParseError(frame.text());
        });
    assertThat(platformPort.published()).isEmpty();
    assertUnsaved();
  }

  /** Clicks the metrics toggle on the general settings page, which saves and then shows the page again. */
  private void clickMetricsToggle() {
    try (MockedStatic<Tasks> tasks = SchedulerForwarding.mockTasks()) {
      tasks.when(Tasks::isFoliaThreading).thenReturn(false);
      tasks.when(Tasks::isPrimaryThread).thenReturn(true);
      ConfigGui.open(admin, "core.$general", 0);
      ArgumentCaptor<ChestMenu> opened = ArgumentCaptor.forClass(ChestMenu.class);
      verify(core.getPlatform().menus(), atLeastOnce()).open(eq(admin), opened.capture());
      MenuButton toggle = opened.getValue().buttons().values().stream()
          .filter((MenuButton button) -> button.icon().lore().stream().anyMatch((String line) -> line.endsWith("core.metrics")))
          .findFirst()
          .orElseThrow();
      toggle.action().click(new MenuClick(admin, mock(MenuSession.class), 0, ClickKind.LEFT));
    }
  }

  private void assertNamesTheParseError(String shown) {
    String plain = MarkupPort.current().plain(shown);
    assertThat(plain).contains("adapt.toml does not parse").contains("line " + brokenLine);
  }

  private void assertUnsaved() throws Exception {
    assertThat(Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8)).isEqualTo(broken);
  }

  private static Field field(Class<?> owner, String name) throws Exception {
    Field field = owner.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }
}
