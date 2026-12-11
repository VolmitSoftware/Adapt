package art.arcane.adapt.client.protocol;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.PreferenceValue;
import art.arcane.adapt.client.view.PreferenceView;
import art.arcane.adapt.client.view.SkillView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FrameCodecTest {
  @Test
  void everyServerFrameSurvivesARoundTrip() throws ClientProtocolException {
    for (Map.Entry<String, ServerFrame> sample : FrameSamples.server().entrySet()) {
      byte[] encoded = FrameCodec.encodeServer(sample.getValue(), ClientProtocol.VERSION);
      assertThat(FrameCodec.decodeServer(encoded, ClientProtocol.VERSION)).as(sample.getKey()).isEqualTo(sample.getValue());
    }
  }

  @Test
  void everyClientFrameSurvivesARoundTrip() throws ClientProtocolException {
    for (Map.Entry<String, ClientFrame> sample : FrameSamples.client().entrySet()) {
      byte[] encoded = FrameCodec.encodeClient(sample.getValue());
      assertThat(FrameCodec.decodeClient(encoded)).as(sample.getKey()).isEqualTo(sample.getValue());
    }
  }

  @Test
  void theDarkModePreferenceAndAPlayersToneSurviveARoundTrip() throws ClientProtocolException {
    CatalogView sample = FrameSamples.catalog();
    PreferenceView darkMode = new PreferenceView(PlayerView.DARK_MODE.preferenceId(), "Dark mode", "LIGHT", List.of(
        new PreferenceChoiceView("LIGHT", "Light", IconRef.item("minecraft:white_stained_glass_pane"), 1),
        new PreferenceChoiceView("DARK", "Dark", IconRef.item("minecraft:black_stained_glass_pane"), 1)), true);
    List<PreferenceView> preferences = new ArrayList<>(sample.preferences());
    preferences.add(darkMode);
    ServerFrame catalog = new ServerFrame.Catalog(new CatalogView(sample.revision(), sample.locale(), sample.skills(), preferences, MasterworkView.NONE));
    PlayerView base = FrameSamples.player();
    List<PreferenceValue> values = new ArrayList<>(base.preferences());
    values.add(new PreferenceValue(PlayerView.DARK_MODE, "DARK"));
    ServerFrame player = new ServerFrame.Player(new PlayerView(base.header(), base.skills(), base.adaptationLevels(), values, base.access()));
    ClientFrame choose = new ClientFrame.SetPreference(PreferenceOwner.PLAYER, "", PlayerView.DARK_MODE.preferenceId(), "LIGHT");

    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(catalog, ClientProtocol.VERSION), ClientProtocol.VERSION)).isEqualTo(catalog);
    ServerFrame decoded = FrameCodec.decodeServer(FrameCodec.encodeServer(player, ClientProtocol.VERSION), ClientProtocol.VERSION);
    assertThat(decoded).isEqualTo(player);
    assertThat(((ServerFrame.Player) decoded).player().tone()).isEqualTo(PageTone.DARK);
    assertThat(FrameCodec.decodeClient(FrameCodec.encodeClient(choose))).isEqualTo(choose);
  }

  @Test
  void aMasterworkToastReachesAnOlderSessionAsASignatureAndAClientWithoutSkillToastsAsAnUnlock() throws ClientProtocolException {
    ServerFrame.Toast toast = new ServerFrame.Toast(ToastKind.MASTERWORK, FrameSamples.ICON, "Windrunner", "Sprinting never tires you",
        "adapt:agility");

    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(toast, ClientProtocol.VERSION), ClientProtocol.VERSION)).isEqualTo(toast);
    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(toast, ClientProtocol.MIN_VERSION), ClientProtocol.MIN_VERSION))
        .isEqualTo(new ServerFrame.Toast(ToastKind.SIGNATURE, FrameSamples.ICON, "Windrunner", "Sprinting never tires you", "adapt:agility"));
    assertThat(toast.plain()).isEqualTo(new ServerFrame.Toast(ToastKind.UNLOCK, FrameSamples.ICON, "Windrunner",
        "Sprinting never tires you", ""));
  }

  @Test
  void aSessionOlderThanTheMasterworkPageGetsTheSkillRouteAndNoneOfThePagesFields() throws ClientProtocolException {
    int older = ClientProtocol.MASTERWORK_PAGE_VERSION - 1;
    ServerFrame.OpenRoute page = new ServerFrame.OpenRoute(new Route.Masterwork("agility"));

    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(page, ClientProtocol.VERSION), ClientProtocol.VERSION)).isEqualTo(page);
    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(page, older), older))
        .isEqualTo(new ServerFrame.OpenRoute(new Route.Skill("agility")));

    ServerFrame.Catalog catalog = new ServerFrame.Catalog(FrameSamples.catalog());
    ServerFrame.Catalog read = (ServerFrame.Catalog) FrameCodec.decodeServer(FrameCodec.encodeServer(catalog, older), older);
    assertThat(read.catalog().masterwork().entry("agility").gains().getFirst().pastMaxLines()).isEmpty();
    assertThat(read.catalog().skills().getFirst().masteries()).isEmpty();
    ServerFrame.Catalog current = (ServerFrame.Catalog) FrameCodec.decodeServer(FrameCodec.encodeServer(catalog, ClientProtocol.VERSION),
        ClientProtocol.VERSION);
    assertThat(current.catalog().masterwork().entry("agility").gains().getFirst().pastMaxLines()).containsExactly(List.of("+3 jumps"));
    assertThat(current.catalog().skills().getFirst().masteries().getFirst().perk()).isEqualTo("Soft landings");
  }

  @Test
  void aSkinsDataReachesCurrentSessionsAndOlderOnesGetTheSkinWithoutIt() throws ClientProtocolException {
    int older = ClientProtocol.SKIN_DATA_VERSION - 1;
    ServerFrame.SkinOpen open = new ServerFrame.SkinOpen(FrameSamples.skin());
    assertThat(open.skin().skin().data()).containsEntry("slot.19", "golem-core-1").containsEntry("golem.body", "iron");

    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(open, ClientProtocol.VERSION), ClientProtocol.VERSION)).isEqualTo(open);
    ServerFrame.SkinOpen read = (ServerFrame.SkinOpen) FrameCodec.decodeServer(FrameCodec.encodeServer(open, older), older);

    assertThat(read.skin().skin().data()).isEmpty();
    assertThat(read.skin().skin().note()).isEqualTo("3/9");
    assertThat(read.skin().skin().cells()).isEqualTo(open.skin().skin().cells());
  }

  @Test
  void aSessionBeforeMasteriesReadsPastTheGroupsAndRefundsAnOlderServerSends() throws ClientProtocolException {
    int older = ClientProtocol.MASTERIES_VERSION - 1;
    FrameWriter groups = new FrameWriter(64, older);
    groups.varInt(1);
    groups.string("adapt:agility/leaps", 256);
    groups.varInt(2);
    groups.varInt(9);
    groups.varInt(4);
    byte[] refunds = groups.toByteArray();
    byte[] player = FrameCodec.encodeServer(new ServerFrame.Player(FrameSamples.player()), older);
    byte[] sent = new byte[player.length - 1 + refunds.length];
    System.arraycopy(player, 0, sent, 0, player.length - 1);
    System.arraycopy(refunds, 0, sent, player.length - 1, refunds.length);

    ServerFrame.Player read = (ServerFrame.Player) FrameCodec.decodeServer(sent, older);

    assertThat(read.player().masteries()).isEmpty();
    assertThat(read.player().adaptationLevels()).isEqualTo(FrameSamples.player().adaptationLevels());
  }

  @Test
  void samplesCoverEveryFrameType() {
    List<Class<?>> serverTypes = FrameSamples.server().values().stream().<Class<?>>map(Object::getClass).toList();
    List<Class<?>> clientTypes = FrameSamples.client().values().stream().<Class<?>>map(Object::getClass).toList();

    assertThat(serverTypes).containsAll(Arrays.asList(ServerFrame.class.getPermittedSubclasses()));
    assertThat(clientTypes).containsAll(Arrays.asList(ClientFrame.class.getPermittedSubclasses()));
  }

  @Test
  void unknownOpcodesFailCleanly() {
    assertThatThrownBy(() -> FrameCodec.decodeClient(new byte[] {(byte) 99}))
        .isInstanceOf(ClientProtocolException.class).hasMessageContaining("unknown client opcode 99");
    assertThatThrownBy(() -> FrameCodec.decodeServer(new byte[] {(byte) 0}, ClientProtocol.VERSION))
        .isInstanceOf(ClientProtocolException.class).hasMessageContaining("unknown server opcode 0");
    assertThatThrownBy(() -> FrameCodec.decodeServer(new byte[] {(byte) FrameCodec.C2S_HELLO, 1, 1}, ClientProtocol.VERSION))
        .isInstanceOf(ClientProtocolException.class);
  }

  @Test
  void emptyTruncatedAndTrailingFramesFail() throws ClientProtocolException {
    byte[] learn = FrameCodec.encodeClient(new ClientFrame.Learn("adapt:agility/wall_jump", 3, 42L));

    assertThatThrownBy(() -> FrameCodec.decodeClient(new byte[0])).isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> FrameCodec.decodeClient(Arrays.copyOf(learn, learn.length - 1)))
        .isInstanceOf(ClientProtocolException.class).hasMessageContaining("ends early");
    assertThatThrownBy(() -> FrameCodec.decodeClient(Arrays.copyOf(learn, learn.length + 1)))
        .isInstanceOf(ClientProtocolException.class).hasMessageContaining("trailing");
  }

  @Test
  void malformedFieldsFail() {
    byte[] invalidUtf8 = {(byte) FrameCodec.C2S_LEARN, 2, (byte) 0xC3, (byte) 0x28, 1, 1};
    byte[] overlongVarint = {(byte) FrameCodec.C2S_PANEL_CLOSED, (byte) 0x81, 0};
    byte[] hugeVarint = {(byte) FrameCodec.C2S_PANEL_CLOSED, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x0F};
    byte[] badEnum = {(byte) FrameCodec.C2S_RESET_PREFERENCE, 7, 1, 'a'};
    byte[] badRoute = {(byte) FrameCodec.C2S_OPEN, 9};
    byte[] badClick = {(byte) FrameCodec.C2S_PANEL_CLICK, 1, 1, 1, 40};

    for (byte[] frame : List.of(invalidUtf8, overlongVarint, hugeVarint, badEnum, badRoute, badClick)) {
      assertThatThrownBy(() -> FrameCodec.decodeClient(frame)).isInstanceOf(ClientProtocolException.class);
    }
  }

  @Test
  void invalidBooleansAndNonFiniteNumbersFail() throws ClientProtocolException {
    byte[] status = FrameCodec.encodeServer(new ServerFrame.HudClear("x"), ClientProtocol.VERSION);
    byte[] badOptional = {(byte) FrameCodec.S2C_TOAST, 0, 1, 'a', 0, 0, 0, 0, 2, 0, 0, 0};
    byte[] xp = FrameCodec.encodeServer(new ServerFrame.XpEarned("a", 1D, 1D, 1, 0D), ClientProtocol.VERSION);
    byte[] nan = Arrays.copyOf(xp, xp.length);
    long bits = Double.doubleToRawLongBits(Double.NaN);
    for (int index = 0; index < 8; index++) {
      nan[3 + index] = (byte) (bits >>> (56 - (index * 8)));
    }

    assertThat(FrameCodec.decodeServer(status, ClientProtocol.VERSION)).isEqualTo(new ServerFrame.HudClear("x"));
    assertThatThrownBy(() -> FrameCodec.decodeServer(badOptional, ClientProtocol.VERSION)).isInstanceOf(ClientProtocolException.class)
        .hasMessageContaining("invalid boolean");
    assertThatThrownBy(() -> FrameCodec.decodeServer(nan, ClientProtocol.VERSION)).isInstanceOf(ClientProtocolException.class)
        .hasMessageContaining("non-finite");
    assertThatThrownBy(() -> FrameCodec.encodeServer(new ServerFrame.XpEarned("a", Double.POSITIVE_INFINITY, 1D, 1, 0D), ClientProtocol.VERSION))
        .isInstanceOf(ClientProtocolException.class);
  }

  @Test
  void declaredCountsBeyondTheirBoundFailBeforeAllocating() {
    byte[] items = {(byte) FrameCodec.S2C_CUSTOM_ITEMS, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0x07};
    byte[] skills = {(byte) FrameCodec.S2C_CATALOG, 1, 1, 'x', (byte) 0x90, 0x4E};

    assertThatThrownBy(() -> FrameCodec.decodeServer(items, ClientProtocol.VERSION)).isInstanceOf(ClientProtocolException.class)
        .hasMessageContaining("exceeds");
    assertThatThrownBy(() -> FrameCodec.decodeServer(skills, ClientProtocol.VERSION)).isInstanceOf(ClientProtocolException.class)
        .hasMessageContaining("exceeds");
  }

  @Test
  void encodingRefusesValuesOutsideTheLimits() {
    String longId = "a".repeat(FrameLimits.MAX_ID_BYTES + 1);
    List<PanelTile> tooManyLines = List.of(new PanelTile(0, IconRef.item("minecraft:paper"), 1, "x",
        Collections.nCopies(FrameLimits.MAX_LINES + 1, "line"), false, null, TileRole.ENTRY, "", "", null, List.of()));

    assertThatThrownBy(() -> FrameCodec.encodeClient(new ClientFrame.Learn(longId, 1, 1L)))
        .isInstanceOf(ClientProtocolException.class).hasMessageContaining("exceeds");
    assertThatThrownBy(() -> FrameCodec.encodeClient(new ClientFrame.Learn("a", -1, 1L)))
        .isInstanceOf(ClientProtocolException.class).hasMessageContaining("negative");
    assertThatThrownBy(() -> FrameCodec.encodeServer(new ServerFrame.PanelOpen(new PanelView(1, 1, "t", 1, PanelLayout.GRID, null, List.of(), tooManyLines)), ClientProtocol.VERSION))
        .isInstanceOf(ClientProtocolException.class);
  }

  @Test
  void oversizedFramesAreRefusedInBothDirections() {
    byte[] inbound = new byte[FrameLimits.MAX_C2S_BYTES + 1];
    inbound[0] = (byte) FrameCodec.C2S_HELLO;
    List<SkillView> skills = new ArrayList<>();
    String text = "x".repeat(FrameLimits.MAX_TEXT_BYTES);
    for (int index = 0; index < 80; index++) {
      skills.add(new SkillView("s" + index, text, text, IconRef.item("minecraft:paper"), 0, true, List.of(),
          List.of(), List.of()));
    }

    assertThatThrownBy(() -> FrameCodec.decodeClient(inbound)).isInstanceOf(ClientProtocolException.class)
        .hasMessageContaining("exceeds");
    assertThatThrownBy(() -> FrameCodec.encodeServer(new ServerFrame.Catalog(new CatalogView(1L, "en_US", skills, List.of(), MasterworkView.NONE)), ClientProtocol.VERSION))
        .isInstanceOf(ClientProtocolException.class).hasMessageContaining("exceeds");
  }

  @Test
  void panelTilesMustFitThePanel() {
    List<PanelTile> outside = List.of(new PanelTile(9, IconRef.item("minecraft:paper"), 1, "x", List.of(), false, null,
        TileRole.ENTRY, "", "", null, List.of()));

    assertThatThrownBy(() -> new PanelView(1, 1, "t", 1, PanelLayout.GRID, null, List.of(), outside))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new PanelView(1, 1, "t", 7, PanelLayout.GRID, null, List.of(), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new PanelPaging(3, 3, 10)).isInstanceOf(IllegalArgumentException.class);
  }
}
