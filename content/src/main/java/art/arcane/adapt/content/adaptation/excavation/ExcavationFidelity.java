package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** Excavation's calls into the modded fidelity ports. Each reports false where its port is unavailable. */
public final class ExcavationFidelity {
  public static final Id SKILL = Id.adapt("excavation");
  /** How fast the ore sonar shell travels. */
  public static final double SONAR_BLOCKS_PER_TICK = 0.8D;

  private static final Rgb DIRT = new Rgb(134, 96, 67);
  private static final Map<String, Rgb> SOIL_TINTS = Map.ofEntries(
      Map.entry("grass_block", new Rgb(118, 92, 60)),
      Map.entry("coarse_dirt", new Rgb(119, 85, 59)),
      Map.entry("rooted_dirt", new Rgb(144, 104, 76)),
      Map.entry("podzol", new Rgb(91, 63, 24)),
      Map.entry("mycelium", new Rgb(111, 99, 105)),
      Map.entry("farmland", new Rgb(82, 52, 30)),
      Map.entry("dirt_path", new Rgb(148, 122, 65)),
      Map.entry("sand", new Rgb(219, 207, 163)),
      Map.entry("red_sand", new Rgb(190, 102, 33)),
      Map.entry("suspicious_sand", new Rgb(219, 207, 163)),
      Map.entry("gravel", new Rgb(130, 127, 126)),
      Map.entry("suspicious_gravel", new Rgb(130, 127, 126)),
      Map.entry("clay", new Rgb(160, 166, 179)),
      Map.entry("mud", new Rgb(60, 57, 60)),
      Map.entry("muddy_mangrove_roots", new Rgb(70, 58, 45)),
      Map.entry("soul_sand", new Rgb(81, 62, 50)),
      Map.entry("soul_soil", new Rgb(75, 57, 46)),
      Map.entry("snow", new Rgb(240, 250, 250)),
      Map.entry("snow_block", new Rgb(240, 250, 250)),
      Map.entry("powder_snow", new Rgb(248, 253, 253)),
      Map.entry("magma_block", new Rgb(142, 63, 31)));

  private ExcavationFidelity() {
  }

  /** The dust colour of a dug or landed-on block, for tinted soil motes; dirt brown for anything unlisted. */
  public static Rgb soilTint(Id block) {
    return block.isMinecraft() ? SOIL_TINTS.getOrDefault(block.path(), DIRT) : DIRT;
  }

  /** The id of Excavation cue {@code name}. */
  public static Id cueId(String name) {
    return Id.adapt("excavation/" + name);
  }

  static {
    LayerLook.declare(cueId("clod_stuck"), LayerLook.item(LayerLook.Anchor.CHEST));
    LayerLook.declare(cueId("dirt_face"), LayerLook.NONE);
    LayerLook.declare(cueId("dirt_pips"), LayerLook.pips(0x8A6A44));
    LayerLook.declare(cueId("grave_rise"), LayerLook.tint(Id.minecraft("coarse_dirt"), 0xCCFFFFFF));
    LayerLook.declare(cueId("mud_lump"), LayerLook.item(LayerLook.Anchor.CHEST, Id.minecraft("mud")));
    LayerLook.declare(cueId("soil_crust"), LayerLook.tint(Id.minecraft("dirt"), 0xCCFFFFFF));
    LayerLook.declare(cueId("sunder_cracks"), LayerLook.ARMOR_CRACK);
  }

  /** Plays cue {@code name}; viewers without it get {@code fallback}. */
  public static void cue(ContentComponent owner, Loc at, String name, FxArgs args, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cueId(name), args), priority, kind, cause, fallback);
  }

  /** As {@link #cue(ContentComponent, Loc, String, FxArgs, FxPriority, FxKind, PlayerRef, Consumer)}, at an entity. */
  public static void cue(ContentComponent owner, EntityRef at, String name, FxArgs args, FxPriority priority,
                         FxKind kind, @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cueId(name), args), priority, kind, cause, fallback);
  }

  /**
   * Plays cue {@code name} on {@code player}'s own client alone for {@code ticks}; false when no client of theirs can,
   * so the caller sends its fallback {@code .only(player)}.
   */
  public static boolean playOwn(ContentComponent owner, PlayerRef player, String name, FxArgs args, int ticks) {
    FxAttach attach = Fx.attachOwn(owner, player, new FxCue(cueId(name), args), FxKind.AESTHETIC);
    if (!attach.active()) {
      return false;
    }
    if (!AdaptApi.scheduler().runEntity(player, attach::end, Math.max(1, ticks))) {
      attach.end();
    }
    return true;
  }

  /** Breaks {@code ordered} as a staged wave; {@code onBreak} does each break. */
  public static boolean breakWave(PlayerRef breaker, List<BlockRef> ordered, int blocksPerTick, int stageTicks,
                                  Consumer<BlockRef> onBreak, @Nullable Runnable onDone) {
    BreakWavePort port = BreakWavePort.current();
    return !ordered.isEmpty() && port.available()
        && port.start(breaker, List.copyOf(ordered), new BreakWaveSpec(Math.max(1, blocksPerTick),
        Math.max(0, stageTicks), onBreak, onDone));
  }

  public static boolean waves() {
    return BreakWavePort.current().available();
  }

  /** Whether thrown bodies report real landings, so strikes can be timed to contact instead of a fixed delay. */
  public static boolean landings() {
    return ThrownPort.current().available();
  }

  public static boolean flies() {
    return FlyInPort.current().available();
  }

  /** Draws {@code item} flying from {@code from} to {@code to}. */
  public static boolean flyIn(ItemRef item, Loc from, EntityRef to, @Nullable Id arriveSound) {
    FlyInPort port = FlyInPort.current();
    return port.available() && port.fly(item.copy(), from, to, new FlyInSpec(Math.max(1, Math.min(8, item.amount())),
        8, 0.6D, arriveSound));
  }

  /** Draws {@code item} flying from {@code from} to a place. */
  public static boolean flyTo(ItemRef item, Loc from, Loc to, @Nullable Id arriveSound) {
    FlyInPort port = FlyInPort.current();
    return port.available() && port.fly(item.copy(), from, to, new FlyInSpec(Math.max(1, Math.min(8, item.amount())),
        10, 0.8D, arriveSound));
  }

  /**
   * Flies {@code item} from {@code from} into {@code player}'s inventory; what does not fit drops at the player.
   * False, with nothing moved, where sprites are unavailable.
   */
  public static boolean pocket(PlayerRef player, ItemRef item, Loc from, @Nullable Id arriveSound) {
    if (!flies() || item.isEmpty() || !player.isOnline()) {
      return false;
    }
    flyIn(item, from, player, arriveSound);
    for (ItemRef left : player.inventory().addItem(item.copy())) {
      player.world().dropItemNaturally(player.location().position(), left);
    }
    return true;
  }

  /** A ground shockwave look reaching {@code radius} in {@code travelTicks}. */
  public static boolean shock(Loc center, double radius, double strength, int travelTicks, @Nullable PlayerRef cause) {
    ShockPort port = ShockPort.current();
    return port.available() && port.shock(center, new ShockSpec(radius, strength, Math.max(1, travelTicks), cause));
  }

  public static boolean shocks() {
    return ShockPort.current().available();
  }

  public static boolean marks(PlayerRef viewer) {
    return MarkPort.current().renders(viewer);
  }

  /** An outline of one block cell for {@code viewer}, seen through walls. */
  public static boolean outline(String channel, String key, PlayerRef viewer, Loc cell, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.box(channel, key, viewer, cell, new Vec3(1D, 1D, 1D),
        MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  /** A dashed-look ghost outline: a faint filled cell. */
  public static boolean ghostOutline(String channel, String key, PlayerRef viewer, Loc cell, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.box(channel, key, viewer, cell, new Vec3(1D, 1D, 1D),
        new MarkStyle(color, 0.45F, 1.0F, false, true), ticks);
  }

  /** An owner-only outline of {@code entity}. */
  public static boolean outline(String channel, PlayerRef viewer, EntityRef entity, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.entity(channel, entity.uuid().toString(), viewer, entity,
        MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  /** A line between two points for {@code viewer}. */
  public static boolean line(String channel, String key, PlayerRef viewer, Loc start, Loc end, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.line(channel, key, viewer, start, end, MarkStyle.outline(color), ticks);
  }

  /** Shows layer {@code name} of Excavation on {@code entity}. */
  public static boolean layer(EntityRef entity, String name, int value, @Nullable Rgb tint, int ticks) {
    LayerPort port = LayerPort.current();
    if (!port.available()) {
      return false;
    }
    LayerSpec spec = LayerSpec.of(cueId(name)).value(value).forTicks(ticks);
    return port.show(entity, tint == null ? spec : spec.tint(tint));
  }

  /** Whether {@code viewer}'s client draws screen and HUD effects from a modded server. */
  public static boolean screens(PlayerRef viewer) {
    return ScreenPort.current().renders(viewer);
  }

  /** Plays a screen effect for {@code viewer}. */
  public static boolean screen(PlayerRef viewer, ScreenFx effect) {
    ScreenPort port = ScreenPort.current();
    return port.renders(viewer) && port.play(viewer, effect);
  }

  /** Places a persistent cue host at {@code at}. */
  public static Optional<Anchor> anchor(Loc at, String channel, String key, String cue, FxArgs args, int ticks) {
    AnchorPort port = AnchorPort.current();
    if (!port.available()) {
      return Optional.empty();
    }
    return port.place(at, new AnchorSpec(cueId(channel), key, new FxCue(cueId(cue), args), ticks, true));
  }

  /** Grants kernel {@code kernel} with {@code charges} ready; false where motion is not predicted. */
  public static boolean charge(PlayerRef player, Id kernel, int level, Map<String, Double> scalars, int charges) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return false;
    }
    port.grant(player, kernel, new MotionTuning(level, scalars));
    port.charge(player, kernel, charges, 0);
    return true;
  }
}
