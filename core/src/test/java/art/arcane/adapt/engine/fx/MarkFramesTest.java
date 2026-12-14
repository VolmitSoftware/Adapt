package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarkFramesTest {
  private final RecordingTransport transport = new RecordingTransport();
  private final WorldRef world = mock(WorldRef.class);
  private PlayerRef capable;
  private PlayerRef vanilla;

  @BeforeEach
  void install() {
    capable = player();
    vanilla = player();
    transport.capable.add(capable.uuid());
    AdaptPorts.install(FidelityChannels.Transport.class, transport);
  }

  @AfterEach
  void uninstall() {
    MarkFrames.INSTANCE.discardViewer(capable.uuid());
    AdaptPorts.uninstall(FidelityChannels.Transport.class);
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    AdaptPorts.uninstall(ViewerGlowPort.class);
  }

  @Test
  void aLineReachesACapableViewerWithItsExactColour() {
    Loc start = new Loc(world, 1.0D, 2.0D, 3.0D);
    Loc end = new Loc(world, 4.0D, 5.0D, 6.0D);

    boolean shown = MarkFrames.INSTANCE.line("demo:line", "a", capable, start, end,
        MarkStyle.outline(Rgb.of(0x123456)), 40);
    boolean refused = MarkFrames.INSTANCE.line("demo:line", "a", vanilla, start, end,
        MarkStyle.outline(Rgb.of(0x123456)), 40);

    assertThat(shown).isTrue();
    assertThat(refused).isFalse();
    assertThat(transport.frames).hasSize(1);
    FxFrame.Mark mark = (FxFrame.Mark) transport.frames.get(0);
    assertThat(mark.kind()).isEqualTo(FxFrame.Mark.Kind.LINE);
    assertThat(mark.color()).isEqualTo(0x123456);
    assertThat(mark.a()).isEqualTo(new Vec3(1.0D, 2.0D, 3.0D));
    assertThat(mark.b()).isEqualTo(new Vec3(4.0D, 5.0D, 6.0D));
    assertThat(mark.durationTicks()).isEqualTo(40);
  }

  @Test
  void anAreaReachesACapableViewerAsItsOwnKindAndAnEmptyOneIsRefused() {
    Loc minimum = new Loc(world, -2.0D, 63.0D, -2.0D);
    MarkStyle style = new MarkStyle(Rgb.of(0x169C9C), 1.0F, 2.5F, true, false);

    boolean shown = MarkFrames.INSTANCE.area("demo:area", "a", capable, minimum, new Vec3(5.0D, 3.0D, 7.0D), style, 200);
    boolean refused = MarkFrames.INSTANCE.area("demo:area", "a", vanilla, minimum, new Vec3(5.0D, 3.0D, 7.0D), style, 200);
    boolean flat = MarkFrames.INSTANCE.area("demo:area", "b", capable, minimum, new Vec3(5.0D, 0.0D, 7.0D), style, 200);

    assertThat(shown).isTrue();
    assertThat(refused).isFalse();
    assertThat(flat).isFalse();
    assertThat(transport.frames).hasSize(1);
    FxFrame.Mark mark = (FxFrame.Mark) transport.frames.get(0);
    assertThat(mark.kind()).isEqualTo(FxFrame.Mark.Kind.AREA);
    assertThat(mark.a()).isEqualTo(new Vec3(-2.0D, 63.0D, -2.0D));
    assertThat(mark.b()).isEqualTo(new Vec3(5.0D, 3.0D, 7.0D));
    assertThat(mark.color()).isEqualTo(0x169C9C);
    assertThat(mark.alpha()).isEqualTo(1.0F);
  }

  @Test
  void aMarkInAnotherWorldIsRefused() {
    Loc elsewhere = new Loc(mock(WorldRef.class), 0.0D, 0.0D, 0.0D);

    assertThat(MarkFrames.INSTANCE.box("demo:box", "a", capable, elsewhere, new Vec3(1.0D, 1.0D, 1.0D),
        MarkStyle.outline(Rgb.of(0xFFFFFF)), 0)).isFalse();
    assertThat(transport.frames).isEmpty();
  }

  @Test
  void blockStatesAreWrittenWithSortedProperties() {
    BlockStateRef state = state();

    assertThat(MarkFrames.stateString(state)).isEqualTo("minecraft:oak_log[axis=y,waterlogged=false]");
  }

  @Test
  void withoutATransportTheDisplayFaceIsTheInstalledPort() {
    AdaptPorts.uninstall(FidelityChannels.Transport.class);

    assertThat(ViewerDisplayPort.current()).isSameAs(PrivateBlockDisplays.INSTANCE);
    assertThat(ViewerGlowPort.current()).isSameAs(LayeredViewerGlow.INSTANCE);
  }

  @Test
  void displaysBecomeGhostsForCapableViewersAndStayDisplaysForOthers() {
    ViewerDisplayPort displays = mock(ViewerDisplayPort.class);
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    Loc at = new Loc(world, 10.4D, 64.0D, -3.2D);
    BlockStateRef state = state();

    boolean marked = ViewerDisplayPort.current().showBlock("demo:ore", "k", capable, at, state, Rgb.of(0xFF0000), 20);
    ViewerDisplayPort.current().showBlock("demo:ore", "k", vanilla, at, state, Rgb.of(0xFF0000), 20);

    assertThat(marked).isTrue();
    verify(displays, never()).showBlock(any(), any(), org.mockito.ArgumentMatchers.eq(capable), any(), any(), any(),
        anyInt());
    verify(displays).showBlock("demo:ore", "k", vanilla, at, state, Rgb.of(0xFF0000), 20);
    FxFrame.Mark mark = (FxFrame.Mark) transport.frames.get(0);
    assertThat(mark.kind()).isEqualTo(FxFrame.Mark.Kind.GHOST);
    assertThat(mark.a()).isEqualTo(new Vec3(10.0D, 64.0D, -4.0D));
    assertThat(mark.blockState()).isEqualTo("minecraft:oak_log[axis=y,waterlogged=false]");
    assertThat(mark.throughWalls()).isTrue();
    assertThat(ViewerDisplayPort.current().isShowing("demo:ore", "k", capable.uuid(), at)).isTrue();

    ViewerDisplayPort.current().clearChannel("demo:ore");

    assertThat(transport.frames.get(transport.frames.size() - 1)).isEqualTo(new FxFrame.MarkClear("demo:ore", ""));
    assertThat(ViewerDisplayPort.current().isShowing("demo:ore", "k", capable.uuid(), at)).isFalse();
    verify(displays).clearChannel("demo:ore");
  }

  @Test
  void glowLayersStackAsExactOutlinesAndClearWhenTheLastGoes() {
    ViewerGlowPort glow = mock(ViewerGlowPort.class);
    when(glow.isAvailable()).thenReturn(true);
    AdaptPorts.install(ViewerGlowPort.class, glow);
    EntityRef target = mock(EntityRef.class);
    UUID targetId = UUID.randomUUID();
    when(target.uuid()).thenReturn(targetId);
    when(target.entityId()).thenReturn(77);
    GlowLayer low = new GlowLayer(Id.adapt("glow/low"), 10);
    GlowLayer high = new GlowLayer(Id.adapt("glow/high"), 90);

    ViewerGlowPort.current().set(low, target, capable, GlowColor.RED);
    ViewerGlowPort.current().set(high, target, capable, Rgb.of(0x00FF7F));
    ViewerGlowPort.current().unset(high, target, capable);
    ViewerGlowPort.current().unset(low, target, capable);

    assertThat(transport.frames).hasSize(4);
    assertThat(((FxFrame.Mark) transport.frames.get(0)).color()).isEqualTo(0xFF5555);
    assertThat(((FxFrame.Mark) transport.frames.get(1)).color()).isEqualTo(0x00FF7F);
    assertThat(((FxFrame.Mark) transport.frames.get(1)).entityId()).isEqualTo(77);
    assertThat(((FxFrame.Mark) transport.frames.get(2)).color()).isEqualTo(0xFF5555);
    assertThat(transport.frames.get(3)).isEqualTo(new FxFrame.MarkClear(MarkedGlow.CHANNEL, targetId.toString()));
    verify(glow, never()).set(any(), any(), any(), any(GlowColor.class));
  }

  private PlayerRef player() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.isOnline()).thenReturn(true);
    when(player.world()).thenReturn(world);
    return player;
  }

  private static BlockStateRef state() {
    BlockStateRef state = mock(BlockStateRef.class);
    when(state.type()).thenReturn(Id.minecraft("oak_log"));
    when(state.properties()).thenReturn(Map.of("waterlogged", "false", "axis", "y"));
    return state;
  }

  private static final class RecordingTransport implements FidelityChannels.Transport {
    private final List<UUID> capable = new ArrayList<>();
    private final List<FxFrame> frames = new ArrayList<>();

    @Override
    public boolean has(UUID player, int capabilityBit) {
      return capabilityBit == FidelityProtocol.MARKS && capable.contains(player);
    }

    @Override
    public void send(UUID player, FxFrame frame, FxPriority priority) {
      frames.add(frame);
    }
  }
}
