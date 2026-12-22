package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.client.AdaptClientApi;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** Ranged's cue, kernel, binding, layer and style ids, and the port calls its abilities share on a modded server. */
public final class RangedFidelity {
  public static final Id SKILL = Id.adapt("ranged");
  private static final Id BOW = Id.minecraft("bow");
  private static final Id CROSSBOW = Id.minecraft("crossbow");
  public static final String MARKS = "adapt:ranged";

  public static final Id CUE_FORCE_WAKE = cue("force_wake");
  public static final Id CUE_FORCE_HIT = cue("force_hit");
  public static final Id CUE_PIERCING = cue("piercing");
  public static final Id CUE_LUNGE_SHOT = cue("lunge_shot");
  public static final Id CUE_WEB_SPLAT = cue("web_splat");
  public static final Id CUE_TRAJECTORY_SIGHT = cue("trajectory_sight");
  public static final Id CUE_FLOATERS = cue("floaters");
  public static final Id CUE_PIN_TETHER = cue("pin_tether");
  public static final Id CUE_RICOCHET = cue("ricochet");
  public static final Id CUE_FETCH = cue("fetch");
  public static final Id CUE_STORMSHOT = cue("stormshot");
  public static final Id CUE_HUNTERS_WEB = cue("hunters_web");
  public static final Id CUE_RECOIL_HOP = cue("recoil_hop");
  public static final Id CUE_CLEAVING_SHOT = cue("cleaving_shot");
  public static final Id CUE_DISENCHANTING_SHOT = cue("disenchanting_shot");
  public static final Id CUE_PAVISE_ARCHER = cue("pavise_archer");
  public static final Id CUE_AIR_DRAW = cue("air_draw");
  public static final Id CUE_REPLAYED_SHOT = cue("replayed_shot");
  public static final Id CUE_ARROW_PEARL = cue("arrow_pearl");
  public static final Id CUE_ANCHOR_SHOT = cue("anchor_shot");
  public static final Id CUE_HEAVY_RELEASE = cue("heavy_release");
  public static final Id CUE_HEAVY_THUNK = cue("heavy_thunk");
  public static final Id CUE_STORMSHOT_HIT = cue("stormshot_hit");
  public static final Id CUE_HEARTSEEKER_RELEASE = cue("heartseeker_release");
  public static final Id CUE_HEARTSEEKER_HIT = cue("heartseeker_hit");
  public static final Id CUE_SEEKER_LOCK = cue("seeker_lock");
  public static final Id CUE_SEEKER_PASS = cue("seeker_pass");
  public static final Id CUE_SEEKER_SNUFF = cue("seeker_snuff");
  public static final Id CUE_SEEK_TRAIL = cue("seek_trail");
  public static final Id CUE_PIERCE_STREAK = cue("pierce_streak");
  public static final Id CUE_PIN_DRAG = cue("pin_drag");
  public static final Id CUE_SIGHT_DRAW = cue("sight_draw");
  public static final Id CUE_SIGHT_LOOSE = cue("sight_loose");
  public static final Id CUE_SIGHT_KILL = cue("sight_kill");
  public static final Id CUE_SIGHT_LOCK = cue("sight_lock");
  public static final Id CUE_WEB_ROT = cue("web_rot");
  public static final Id CUE_WEB_BIND = cue("web_bind");
  public static final Id CUE_WEB_CUT = cue("web_cut");
  public static final Id CUE_RICOCHET_BOLT_BOUNCE = cue("ricochet_bolt_bounce");
  public static final Id CUE_AIR_DRAW_REFILL = cue("air_draw_refill");
  public static final Id CUE_AIR_DRAW_HOVER = cue("air_draw_hover");
  public static final Id CUE_SPOTTER_SIGHT = cue("spotter_sight");

  public static final Id KERNEL_LUNGE_SHOT = Id.adapt("ranged/lunge_shot");
  public static final Id KERNEL_RECOIL_HOP = Id.adapt("ranged/recoil_hop");
  public static final Id KERNEL_AIR_DRAW = Id.adapt("ranged/air_draw");
  public static final Id KERNEL_RUNNING_RELEASE = Id.adapt("ranged/running_release");

  public static final Id LAYER_LODGED_ARROW = LayerLook.declare(layer("lodged_arrow"), LayerLook.NONE);
  public static final Id LAYER_PIN_TETHER = LayerLook.declare(layer("pin_tether"), LayerLook.tint(Id.minecraft("cobweb"), 0xE0FFFFFF));
  public static final Id LAYER_TIP_ITEM = LayerLook.declare(layer("tip_item"), LayerLook.item(LayerLook.Anchor.HAND));
  public static final Id LAYER_LIMP = LayerLook.declare(layer("limp"), LayerLook.NONE);
  public static final Id LAYER_SUNDER = LayerLook.declare(layer("sunder"), LayerLook.ARMOR_CRACK);
  public static final Id LAYER_FRAILTY = LayerLook.declare(layer("frailty"), LayerLook.tint(Id.minecraft("soul_sand"), 0xB0302830));
  public static final Id LAYER_PET_INTENT = LayerLook.declare(layer("pet_intent"), LayerLook.NONE);

  public static final Id STYLE_ECHO_BOLT = Id.adapt("ranged/echo_bolt");
  public static final Id STYLE_BONE_BOLT = Id.adapt("ranged/bone_bolt");
  public static final Id STYLE_FLAME_BOLT = Id.adapt("ranged/flame_bolt");

  public static final Id SOUND_HEAVY_THUNK = AdaptIds.Sounds.RANGED_HEAVY_THUNK;

  /** A fetched or returned item spinning on its way into the hand. */
  public static final FlyInSpec RETURN_FLIGHT = new FlyInSpec(1, 10, 0.8D, Sounds.ENTITY_ITEM_PICKUP);
  /** A recovered arrow flying back tip first along its arc. */
  public static final FlyInSpec ARROW_RETURN_FLIGHT = RETURN_FLIGHT.turning(FlyInSpec.Orientation.NOSE_FIRST);
  /** How far from a fallback emitter's anchor a plain viewer may stand and still be sent its particles. */
  static final double PLAIN_REACH = 64D;

  private RangedFidelity() {
  }

  private static Id cue(String name) {
    return Id.adapt("ranged/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("ranged/" + name);
  }

  /**
   * Runs {@code draw} on an emitter at {@code at} sent to one nearby player whose client draws no cues, once per such
   * player: the plain share of an effect whose cue viewers already see it drawn.
   */
  public static void plain(ContentComponent owner, Loc at, FxPriority priority, FxKind kind, @Nullable PlayerRef cause,
                           Consumer<FxEmitter> draw) {
    FxEmitter emitter = null;
    for (PlayerRef viewer : at.world().players()) {
      Loc stands = viewer.location();
      if (stands == null || stands.distanceSquared(at) > PLAIN_REACH * PLAIN_REACH || !DisplayRig.fallbackViewer(viewer)) {
        continue;
      }
      if (emitter == null) {
        emitter = Fx.now(owner, at, priority, kind, cause);
      }
      draw.accept(emitter.only(viewer));
    }
  }

  /** Draws the item flying from {@code from} to {@code to}; false where no client draws it. */
  public static boolean flyTo(@Nullable ItemRef item, Loc from, EntityRef to, FlyInSpec spec) {
    FlyInPort port = FlyInPort.current();
    return item != null && !item.isEmpty() && port.available() && port.fly(item, from, to, spec);
  }

  /** Outlines {@code target} for {@code viewer} alone; false where the viewer's client draws no marks. */
  public static boolean outline(PlayerRef viewer, String key, EntityRef target, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer)
        && marks.entity(MARKS, key, viewer, target, MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  /**
   * The arrow re-fired as a bolt that keeps its damage, pierce and look, shaped further by {@code shape}; empty where
   * bolts do not exist.
   */
  public static Optional<Bolt> adoptArrow(ProjectileRef arrow, UnaryOperator<BoltSpec.Builder> shape) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available() || !arrow.isValid()) {
      return Optional.empty();
    }
    return bolts.adopt(arrow, shape.apply(BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .damage(arrow.damage())
        .pierce(arrow.pierceLevel())
        .keepsLook()).build());
  }

  /** Turns the projectile into a bolt that keeps its identity; empty where bolts do not exist. */
  public static Optional<Bolt> adopt(ProjectileRef projectile, BoltSpec spec) {
    BoltPort bolts = BoltPort.current();
    return bolts.available() ? bolts.adopt(projectile, spec) : Optional.empty();
  }

  /** Whether the player's own client runs Ranged's kernels. */
  public static boolean predicts(PlayerRef player) {
    return MotionLedger.port().available() && AdaptClientApi.renders(player, ClientFeature.MOTION);
  }

  /** Whether a bow or crossbow is in either hand: Ranged's air kernels follow Use, which eating and shields share. */
  public static boolean holdsLauncher(PlayerRef player) {
    return launcher(player.inventory().mainHand()) || launcher(player.inventory().offHand());
  }

  private static boolean launcher(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && (BOW.equals(item.type()) || CROSSBOW.equals(item.type()));
  }

  /** Runs {@code resync} a tick later, once the hands hold what the event changed them to. */
  public static void resyncHands(PlayerRef player, Runnable resync) {
    if (predicts(player)) {
      AdaptApi.scheduler().runEntity(player, resync, 1L);
    }
  }

  /** Grants the kernel at {@code level} with {@code scalars}, armed only while a launcher is held, or revokes it at level 0; true when granted. */
  public static boolean syncKernel(PlayerRef player, Id kernel, int level, Map<String, Double> scalars) {
    if (!predicts(player)) {
      return false;
    }
    if (level <= 0) {
      MotionLedger.port().revoke(player, kernel);
      return false;
    }
    Map<String, Double> tuned = new HashMap<>(scalars);
    tuned.put(RangedKernels.ARMED, holdsLauncher(player) ? 1D : 0D);
    MotionLedger.port().grant(player, kernel, new MotionTuning(level, tuned));
    return true;
  }
}
