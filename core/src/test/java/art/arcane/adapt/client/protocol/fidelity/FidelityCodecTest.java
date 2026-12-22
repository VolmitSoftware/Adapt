package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class FidelityCodecTest {
  private static final Vec3 AT = new Vec3(10.5D, 64.25D, -3.125D);
  private static final Id SKILL = Id.adapt("agility");
  private static final ParticleSpec CRIT = ParticleSpec.of(Id.minecraft("crit"));
  private static final FxArgs ARGS = FxArgs.builder().number("radius", 2.5D).integer("count", 7).flag("loud", true)
      .vector("dir", new Vec3(0, 1, 0)).color("tint", new Rgb(10, 20, 30)).id("sound", Id.minecraft("block.anvil.land"))
      .entity("target", new UUID(1L, 2L)).text("label", "hi").build();

  static Stream<FxShape> shapes() {
    return Stream.of(
        new FxShape.Point(CRIT, 5, 0.5D, 1.0D, -0.5D, 0.25D, 0.1D),
        new FxShape.Ring(ParticleSpec.dust(new Rgb(255, 0, 128), 1.5F), 2.0D, 24, 0.1D),
        new FxShape.Arc(new ParticleSpec(Id.minecraft("dust_color_transition"),
            new ParticleData.DustTransition(new Rgb(1, 2, 3), new Rgb(4, 5, 6), 0.75F)), 3.0D, 12, 1.0D, 2.0D, 0.5D),
        new FxShape.Helix(new ParticleSpec(Id.minecraft("block"),
            new ParticleData.Block(new FidelityCodec.WireBlockState("minecraft:wheat[age=7]"))), 1.0D, 2.0D, 32, 0.5D),
        new FxShape.Orbit(new ParticleSpec(Id.minecraft("entity_effect"), new ParticleData.Color(new Rgb(9, 9, 9))),
            4, 1.5D, 0.25D, 1.0D),
        new FxShape.Line(new ParticleSpec(Id.minecraft("sculk_charge"), new ParticleData.Power(0.5F)), 3.0D, -1.0D,
            2.0D, 16),
        new FxShape.Burst(CRIT, 20, 0.4D),
        new FxShape.Column(CRIT, 8, 2.5D),
        new FxShape.Dome(CRIT, 3.0D, 48),
        new FxShape.Trail(CRIT, 1.0D, 0.0D, 0.0D, 4.0D, 10));
  }

  static Stream<FxFrame> fxFrames() {
    return Stream.of(
        new FxFrame.Shape(SKILL, Id.adapt("stealth"), AT, new FxShape.Burst(CRIT, 3, 0.2D), 0x112233, true),
        new FxFrame.Shape(null, null, AT, new FxShape.Ring(CRIT, 1.0D, 8, 0.0D), FxFrame.NO_COLOR, false),
        new FxFrame.Cue(Id.adapt("agility/wall_kick"), SKILL, AT, FxFrame.NO_ENTITY, ARGS),
        new FxFrame.Cue(Id.adapt("shock"), null, AT, 42, FxArgs.EMPTY),
        new FxFrame.CueAttach(7, Id.adapt("stealth/void_step"), SKILL, 99, ARGS),
        new FxFrame.CueUpdate(7, ARGS),
        new FxFrame.CueEnd(7),
        new FxFrame.Mark("ore_sight", "a", FxFrame.Mark.Kind.GHOST, AT, new Vec3(1, 1, 1), FxFrame.NO_ENTITY,
            "minecraft:diamond_ore", 0x00FFAA, 0.5F, 2.0F, true, true, 200),
        new FxFrame.Mark("trap", "", FxFrame.Mark.Kind.ENTITY, AT, AT, 5, null, -1, 1.0F, 1.0F, false, false, 0),
        new FxFrame.Mark("runes", "gear", FxFrame.Mark.Kind.TEXT, AT, AT, 5, null, 0x8844FF, 1.0F, 1.0F, false, true,
            60, "Sharpness V\nUnbreaking III", 0.0F),
        new FxFrame.Mark("patient", "bar", FxFrame.Mark.Kind.HEALTH_BAR, AT, AT, 9, null, 0xFF2222, 1.0F, 1.0F, false,
            true, 0, null, 0.35F),
        new FxFrame.Mark("alarm", "snare", FxFrame.Mark.Kind.EDGE, AT, AT, FxFrame.NO_ENTITY, null, 0xFFAA00, 1.0F,
            1.0F, false, true, 100),
        new FxFrame.Mark("compass", "ravager", FxFrame.Mark.Kind.COMPASS, AT, AT, FxFrame.NO_ENTITY, null, 0xFFFFFF,
            1.0F, 1.0F, false, true, 0),
        new FxFrame.Mark("golemancy-node-outline", "0:64:0:UP", FxFrame.Mark.Kind.AREA, AT, new Vec3(5, 3, 7),
            FxFrame.NO_ENTITY, null, 0x169C9C, 1.0F, 2.5F, true, false, 200),
        new FxFrame.MarkClear("ore_sight", ""),
        new FxFrame.ScreenFx(Id.adapt("screen/vignette"), 0.7F, 5, -1, 10, 0xFF0000),
        new FxFrame.ScreenFxStop(Id.adapt("screen/vignette")),
        new FxFrame.Layer(3, Id.adapt("unarmed/pressure_points"), 2, 0xABCDEF, Id.minecraft("bone"), 100,
            LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount()),
        new FxFrame.Layer(3, Id.adapt("stealth/death_mark"), 0, -1, null, 0, LayerLook.NONE),
        new FxFrame.LayerClear(3, null),
        new FxFrame.LayerClear(3, Id.adapt("stealth/death_mark")),
        new FxFrame.BreakWave(4, List.of(new BlockPos(1, 2, 3), new BlockPos(-4, -64, 300)), 2, 6),
        new FxFrame.Shock(AT, 6.0D, 1.5D, 12),
        new FxFrame.Shock(AT, 4.0D, 1.0D, 8, new Vec3(0.0D, 0.0D, 1.0D), 60.0D),
        new FxFrame.EnchantClues(1, List.of(Id.minecraft("sharpness"), Id.minecraft("looting")), List.of(3, 2)),
        new FxFrame.EnchantClues(0, List.of(), List.of()),
        new FxFrame.EnchantClues(2, List.of(Id.minecraft("mending"), Id.adapt("blast_mining")), List.of(1, 2),
            Arrays.asList(Id.minecraft("experience_bottle"), null)),
        new FxFrame.FlyIn(Id.minecraft("emerald"), 3, AT, new Vec3(0, 0, 0), FxFrame.NO_ENTITY, 20, 1.5D, null),
        new FxFrame.FlyIn(Id.minecraft("emerald"), 1, AT, AT, 8, 10, 0.0D, Id.minecraft("entity.item.pickup")),
        new FxFrame.FlyIn(Id.minecraft("air"), 4, AT, AT, 8, 10, 0.5D, null, 25, FlyInSpec.FlightEnd.HAND,
            FlyInSpec.Orientation.SPIN),
        new FxFrame.FlyIn(Id.minecraft("arrow"), 1, AT, AT, 8, 10, 0.8D, null, 0, FlyInSpec.FlightEnd.OFF_HAND,
            FlyInSpec.Orientation.NOSE_FIRST),
        new FxFrame.FlyIn(Id.minecraft("ender_pearl"), 2, AT, AT, FxFrame.NO_ENTITY, 5, 0.0D, null, 0,
            FlyInSpec.FlightEnd.POINT, FlyInSpec.Orientation.SPIN),
        new FxFrame.FlyIn(Id.minecraft("wheat"), 1, AT, AT, 8, 10, 0.6D, null, 0, FlyInSpec.FlightEnd.MOUTH,
            FlyInSpec.Orientation.SPIN),
        new FxFrame.TickScale(11, 2.5D, 40),
        new FxFrame.Hud(Id.adapt("hud/hourglass"), FxArgs.builder().number("value", 0.4D).flag("reverse", true).build()),
        new FxFrame.HudClear(Id.adapt("hud/pips"), "dash"),
        new FxFrame.HudClear(Id.adapt("hud/pips"), null),
        new FxFrame.ClientState(Id.adapt("client/draw_fov"), FxArgs.builder().number("scale", 0.5D).integer("ticks", 40).build()),
        new FxFrame.Glint(9, 0, 1.0F, 0.0F, 30),
        new FxFrame.Nameplate(9, "Runes 3/4", 60),
        new FxFrame.Nameplate(9, null, 0),
        new FxFrame.EntityTween(9, List.of(0.36F, 0.5F, 1.03F, 1.0F)),
        new FxFrame.EntityTween(9, List.of(1.0F)));
  }

  static Stream<MotionFrame.ToServer> clientFrames() {
    return Stream.of(
        new MotionFrame.MotionAct(Id.adapt("agility/wall_jump"), 12, 123456789012L, AT, new Vec3(0.1, 0.4, -0.2), 3, 1),
        new MotionFrame.HoldAct(MotionFrame.HoldAct.Kind.THROW, new Vec3(0, 0, 1)),
        new MotionFrame.KeyAct(Id.adapt("agility/wall_jump"), true, true),
        new MotionFrame.GravityAct(Id.adapt("architect/gravity_shift"), 2));
  }

  static Stream<MotionFrame.ToClient> serverFrames() {
    return Stream.of(
        new MotionFrame.MotionState(Id.adapt("agility/wall_jump"), true, 3, Map.of("power", 1.25D, "cooldown", 20.0D), 2,
            10),
        new MotionFrame.MotionState(Id.adapt("agility/wall_jump"), false, 0, Map.of(), 0, 0),
        new MotionFrame.MotionCorrect(Id.adapt("agility/wall_jump"), 12, AT, new Vec3(0, 0, 0), 1, 5, 2),
        new MotionFrame.HoldState(1, 2, new Vec3(0.3, 1.2, 0.5), 0.25F),
        new MotionFrame.HoldState(1, -1, new Vec3(0, 0, 0), 0.0F),
        new MotionFrame.GravityState(1, 3, 1, 9000L, 6, 200, true),
        new MotionFrame.SurfaceSet(Id.adapt("seaborne/water_walk"), 1, 3.5D, List.of(new BlockPos(0, 63, 0))),
        new MotionFrame.SurfaceClear(Id.adapt("seaborne/water_walk")),
        new MotionFrame.MotionSeed(Id.adapt("stealth/shadow_step"), 2, new Vec3(4.5D, 64.0D, -2.0D)),
        new MotionFrame.MotionSeed(Id.adapt("stealth/shadow_step"), MotionFrame.MotionSeed.KEEP_PHASE, Vec3.ZERO),
        new MotionFrame.MotionImpulse(new Vec3(0.4D, 0.6D, -0.1D)));
  }

  @ParameterizedTest
  @MethodSource("fxFrames")
  void fxFramesRoundTrip(FxFrame frame) throws ClientProtocolException {
    byte[] encoded = FxFrameCodec.encode(frame);

    assertThat(encoded[0] & 0xFF).isEqualTo(frame.opcode());
    assertThat(FxFrameCodec.decode(encoded)).isEqualTo(frame);
    assertThat(FxFrameCodec.encode(FxFrameCodec.decode(encoded))).isEqualTo(encoded);
  }

  @ParameterizedTest
  @MethodSource("shapes")
  void everyShapeAndParticleDataRoundTrips(FxShape shape) throws ClientProtocolException {
    FxFrame.Shape frame = new FxFrame.Shape(SKILL, null, AT, shape, 0xFFFFFF, false);

    assertThat(FxFrameCodec.decode(FxFrameCodec.encode(frame))).isEqualTo(frame);
  }

  @Test
  void everyFxOpcodeIsCovered() {
    assertThat(fxFrames().map(FxFrame::opcode).distinct().sorted()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11,
        12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22);
    assertThat(shapes().map(FxShape::code).distinct().sorted()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
  }

  @ParameterizedTest
  @MethodSource("clientFrames")
  void serverboundMotionFramesRoundTrip(MotionFrame.ToServer frame) throws ClientProtocolException {
    assertThat(MotionFrameCodec.decodeClient(MotionFrameCodec.encodeClient(frame))).isEqualTo(frame);
  }

  @ParameterizedTest
  @MethodSource("serverFrames")
  void clientboundMotionFramesRoundTrip(MotionFrame.ToClient frame) throws ClientProtocolException {
    assertThat(MotionFrameCodec.decodeServer(MotionFrameCodec.encodeServer(frame))).isEqualTo(frame);
  }

  @Test
  void scalarsEncodeInNameOrder() {
    Map<String, Double> forward = new java.util.LinkedHashMap<>();
    forward.put("a", 1.0D);
    forward.put("b", 2.0D);
    Map<String, Double> backward = new java.util.LinkedHashMap<>();
    backward.put("b", 2.0D);
    backward.put("a", 1.0D);

    assertThat(MotionFrameCodec.encodeServer(new MotionFrame.MotionState(SKILL, true, 1, forward, 0, 0)))
        .isEqualTo(MotionFrameCodec.encodeServer(new MotionFrame.MotionState(SKILL, true, 1, backward, 0, 0)));
  }

  @Test
  void itemParticlesDoNotTravel() {
    ParticleSpec item = new ParticleSpec(Id.minecraft("item"), new ParticleData.Item(mock(ItemRef.class)));

    assertThat(FidelityCodec.encodable(item)).isFalse();
    assertThat(FidelityCodec.encodable(CRIT)).isTrue();
    assertThatThrownBy(() -> FxFrameCodec.encode(new FxFrame.Shape(null, null, AT, new FxShape.Burst(item, 1, 0),
        0, false))).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void decodedBlockStatesKeepTheirTypeAndProperties() {
    FidelityCodec.WireBlockState state = new FidelityCodec.WireBlockState("minecraft:wheat[age=7,lit=false]");

    assertThat(state.type()).isEqualTo(Id.minecraft("wheat"));
    assertThat(state.property("age")).isEqualTo("7");
    assertThat(state.properties()).containsOnlyKeys("age", "lit");
    assertThat(new FidelityCodec.WireBlockState("minecraft:air").isAir()).isTrue();
  }

  @Test
  void malformedFramesAreRefused() {
    byte[] valid = FxFrameCodec.encode(new FxFrame.CueEnd(1));

    assertThatThrownBy(() -> FxFrameCodec.decode(new byte[0])).isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> FxFrameCodec.decode(new byte[]{99})).isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> FxFrameCodec.decode(Arrays.copyOf(valid, valid.length - 1)))
        .isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> FxFrameCodec.decode(Arrays.copyOf(valid, valid.length + 1)))
        .isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> MotionFrameCodec.decodeClient(new byte[]{16}))
        .isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> MotionFrameCodec.decodeServer(new byte[]{1}))
        .isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> MotionFrameCodec.decodeClient(new byte[FidelityCodec.MAX_MOTION_C2S_BYTES + 1]))
        .isInstanceOf(ClientProtocolException.class);
  }

  @Test
  void flyInsRefuseAnUnknownEndOrOrientation() {
    byte[] valid = FxFrameCodec.encode(new FxFrame.FlyIn(Id.minecraft("arrow"), 1, AT, AT, 8, 10, 0.8D, null, 0,
        FlyInSpec.FlightEnd.HAND, FlyInSpec.Orientation.NOSE_FIRST));
    byte[] badEnd = valid.clone();
    badEnd[badEnd.length - 2] = (byte) FlyInSpec.FlightEnd.values().length;
    byte[] badOrientation = valid.clone();
    badOrientation[badOrientation.length - 1] = (byte) FlyInSpec.Orientation.values().length;

    assertThatThrownBy(() -> FxFrameCodec.decode(badEnd)).isInstanceOf(ClientProtocolException.class);
    assertThatThrownBy(() -> FxFrameCodec.decode(badOrientation)).isInstanceOf(ClientProtocolException.class);
  }

  @Test
  void entityTweensRefuseEmptyOversizedOrBrokenCurves() {
    assertThatThrownBy(() -> new FxFrame.EntityTween(1, List.of())).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new FxFrame.EntityTween(1, List.of(1.0F, Float.NaN))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new FxFrame.EntityTween(1, List.of(0.0F))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new FxFrame.EntityTween(1, Collections.nCopies(256, 1.0F)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> FxFrameCodec.decode(new byte[]{22, 0, 0, 0, 1, 0})).isInstanceOf(ClientProtocolException.class);
  }

  @Test
  void nonFiniteNumbersAreRefusedOnEncode() {
    assertThatThrownBy(() -> FxFrameCodec.encode(new FxFrame.Shock(new Vec3(Double.NaN, 0, 0), 1, 1, 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void oversizedListsAreRefusedOnEncode() {
    List<BlockPos> cells = Collections.nCopies(FidelityCodec.MAX_POSITIONS + 1, new BlockPos(0, 0, 0));

    assertThatThrownBy(() -> FxFrameCodec.encode(new FxFrame.BreakWave(1, cells, 1, 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
