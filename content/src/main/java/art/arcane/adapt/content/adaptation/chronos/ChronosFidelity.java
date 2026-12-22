package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * The modded Chronos pieces the pair abilities share: frozen and sped-up ticks, afterimage marks, layers and HUD
 * pulses. Each call does nothing and returns false where the port behind it is missing.
 */
public final class ChronosFidelity {
  public static final Rgb CHRONO = new Rgb(226, 196, 120);
  public static final Rgb ICE = new Rgb(150, 210, 255);
  public static final String MARKS = "adapt:chronos";
  private static final String BOOSTS = "adapt:chronos/time_boost";
  public static final Id BARK_LAYER = LayerLook.declare(Id.adapt("chronos/petrified_bark"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44));
  public static final Id CRACK_LAYER = LayerLook.declare(Id.adapt("chronos/crack"), LayerLook.NONE);
  public static final Id DIM_EYES_LAYER = LayerLook.declare(Id.adapt("chronos/dimmed_eyes"), LayerLook.NONE);
  public static final Id GLINT_LAYER = LayerLook.declare(Id.adapt("chronos/blade_glint"), LayerLook.NONE);
  public static final Id SHIMMER_LAYER = LayerLook.declare(Id.adapt("chronos/sand_shimmer"), LayerLook.NONE);
  public static final Id DOUBLE_LAYER = LayerLook.declare(Id.adapt("chronos/double_image"), LayerLook.NONE);
  public static final Id STACK_LAYER = LayerLook.declare(Id.adapt("chronos/touch_stacks"), LayerLook.pips(0xE8C15A));

  private ChronosFidelity() {
  }

  /** Stops a projectile's ticks so it hangs with spin and momentum kept; false where entity ticks do not scale. */
  public static boolean hang(ProjectileRef projectile, int ticks) {
    return projectile.isValid() && TimePort.current().entitiesAvailable()
        && TimePort.current().scale(projectile, 0D, Math.max(1, ticks));
  }

  /** Runs a projectile at {@code factor} of its rate for {@code ticks}. */
  public static boolean crawl(ProjectileRef projectile, double factor, int ticks) {
    return projectile.isValid() && TimePort.current().entitiesAvailable()
        && TimePort.current().scale(projectile, factor, Math.max(1, ticks));
  }

  /** Gives an entity extra ticks at {@code factor} for {@code ticks}. */
  public static boolean hasten(EntityRef entity, double factor, int ticks) {
    return TimePort.current().entitiesAvailable() && TimePort.current().scale(entity, factor, Math.max(1, ticks));
  }

  /**
   * Runs {@code entity} at {@code factor} for {@code ticks} where entity ticks scale; elsewhere timed movement speed
   * and attack damage multipliers under {@code slot}, removed when the time runs out. A fallback of 0 is skipped.
   */
  public static boolean hastenOrBoost(LivingRef entity, double factor, int ticks, String slot, double fallbackSpeed,
                                      double fallbackDamage) {
    if (!entity.isValid() || entity.isDead() || ticks <= 0) {
      return false;
    }
    if (ChronosTime.real()) {
      return hasten(entity, factor, ticks);
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    boolean boosted = false;
    if (fallbackSpeed != 0D && Double.isFinite(fallbackSpeed)) {
      attributes.applyTimed(entity, BOOSTS, slot + "_speed", Attributes.MOVEMENT_SPEED, fallbackSpeed,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
      boosted = true;
    }
    if (fallbackDamage != 0D && Double.isFinite(fallbackDamage)) {
      attributes.applyTimed(entity, BOOSTS, slot + "_damage", Attributes.ATTACK_DAMAGE, fallbackDamage,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
      boosted = true;
    }
    return boosted;
  }

  /** Runs a ticking block at {@code factor} for {@code ticks}, unless it is exempt. */
  public static boolean accelerate(BlockRef block, double factor, int ticks) {
    TimePort time = TimePort.current();
    return time.blocksAvailable() && !time.exempt(block) && time.accelerate(block, factor, Math.max(1, ticks));
  }

  /** A line for {@code viewer} from {@code start} to {@code end} in the Chronos colour. */
  public static boolean line(PlayerRef viewer, String key, Loc start, Loc end, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.line(MARKS, key, viewer, start, end, MarkStyle.outline(color), ticks);
  }

  /** An outline on {@code entity} for {@code viewer}. */
  public static boolean outline(PlayerRef viewer, String key, EntityRef entity, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.entity(MARKS, key, viewer, entity,
        MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  /** A block ghost for {@code viewer}: a faint copy of {@code block} where it stands. */
  public static boolean ghost(PlayerRef viewer, String key, BlockRef block, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.ghost(MARKS, key, viewer, block.location(), block.state(),
        MarkStyle.outline(CHRONO).filled(0.35F), ticks);
  }

  /** A box mark of {@code size} at {@code minimum} for {@code viewer}. */
  public static boolean box(PlayerRef viewer, String key, Loc minimum, Vec3 size, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.box(MARKS, key, viewer, minimum, size, MarkStyle.outline(color), ticks);
  }

  public static boolean layer(EntityRef entity, Id layer, int value, @Nullable Rgb tint, int ticks) {
    LayerPort layers = LayerPort.current();
    if (!layers.available()) {
      return false;
    }
    LayerSpec spec = LayerSpec.of(layer).value(value).forTicks(ticks);
    return layers.show(entity, tint == null ? spec : spec.tint(tint));
  }

  public static void hideLayer(EntityRef entity, Id layer) {
    LayerPort.current().hide(entity, layer);
  }

  /** {@code item} flies from {@code from} to {@code to} with a sand trail. */
  public static boolean fly(ItemRef item, Loc from, EntityRef to) {
    return item != null && !item.isEmpty() && FlyInPort.current().fly(item, from, to, FlyInSpec.SINGLE);
  }

  public static boolean fly(ItemRef item, Loc from, Loc to) {
    return item != null && !item.isEmpty() && FlyInPort.current().fly(item, from, to, FlyInSpec.SINGLE);
  }

  /** Plays a cue that only exists for clients that know it: nothing is drawn for the rest. */
  public static void accent(ContentComponent owner, Loc at, Id cue, FxArgs args, @Nullable PlayerRef cause) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.TRANSITION, FxKind.AESTHETIC, cause, (FxEmitter unused) -> {
    });
  }

  public static void accent(ContentComponent owner, EntityRef at, Id cue, FxArgs args, @Nullable PlayerRef cause) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.TRANSITION, FxKind.AESTHETIC, cause, (FxEmitter unused) -> {
    });
  }

  /** Shows or updates a HUD widget under {@code key} for {@code ticks}; false where the client does not draw it. */
  public static boolean hud(PlayerRef viewer, Id widget, String key, int ticks, FxArgs.Builder args) {
    ScreenPort screen = ScreenPort.current();
    return screen.renders(viewer) && screen.hud(viewer, widget, args.text(HudWidgets.KEY, key)
        .integer(HudWidgets.TICKS, Math.max(1, ticks)).build());
  }

  /** An hourglass holding {@code sand} (0 to 1) that runs out over {@code ticks}, or fills when {@code reverse}. */
  public static boolean hourglass(PlayerRef viewer, String key, double sand, boolean reverse, Rgb color, int ticks) {
    return hud(viewer, HudWidgets.HOURGLASS, key, ticks, FxArgs.builder()
        .number(HudWidgets.VALUE, Math.max(0D, Math.min(1D, sand)))
        .flag(HudWidgets.REVERSE, reverse)
        .color(HudWidgets.COLOR, color));
  }

  /** A ring on the {@code effect} icon marking the {@code bonus} share (0 to 1) of its time, for {@code ticks}. */
  public static boolean effectRing(PlayerRef viewer, Id effect, double bonus, Rgb color, int ticks) {
    return hud(viewer, HudWidgets.EFFECT_RING, effect.toString(), ticks, FxArgs.builder()
        .id(HudWidgets.EFFECT, effect)
        .number(HudWidgets.VALUE, Math.max(0D, Math.min(1D, bonus)))
        .color(HudWidgets.COLOR, color));
  }

  /** Ends one keyed widget; clearHud would take every key of the widget. */
  public static void endHud(PlayerRef viewer, Id widget, String key) {
    hud(viewer, widget, key, 1, FxArgs.builder());
  }
}
