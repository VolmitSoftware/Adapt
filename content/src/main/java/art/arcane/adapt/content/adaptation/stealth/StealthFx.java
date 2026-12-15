package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Optional;

import org.jetbrains.annotations.Nullable;

/** What the Stealth abilities share on a platform with registered content: the veil, smoke looks and shade colours. */
public final class StealthFx {
  private static final Id GUNPOWDER = Id.minecraft("gunpowder");
  public static final Rgb SHADE = new Rgb(72, 58, 112);
  public static final Rgb THREAT = new Rgb(214, 48, 48);
  public static final Rgb WARY = new Rgb(150, 150, 150);
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final float STEP_PULSE_STRENGTH = 0.32F;
  private static final int STEP_PULSE_IN_TICKS = 2;
  private static final int STEP_PULSE_HOLD_TICKS = 2;
  private static final int STEP_PULSE_OUT_TICKS = 10;

  private StealthFx() {
  }

  /** How a cloud thrown with {@code ammo} looks: gunpowder smoke, or dust tinted by the block thrown. */
  public static FxArgs smokeLook(Id ammo) {
    return FxArgs.builder().id("ammo", ammo).number("alpha", 0D).build();
  }

  /** A smoke look carrying {@code tint}, for clouds laced with an effect. */
  public static FxArgs smokeTint(Rgb tint) {
    return FxArgs.builder().color("tint", tint).number("alpha", 0D).build();
  }

  /** {@code look} for a smoke volume whose smoke is drawn as puffs: its shell is left undrawn. */
  public static FxArgs shellless(FxArgs look) {
    FxArgs.Builder args = FxArgs.builder().number("alpha", 0D);
    if (look.has("ammo")) {
      args.id("ammo", look.id("ammo", null));
    }
    if (look.has("tint")) {
      args.color("tint", look.color("tint", null));
    }
    if (look.has("block")) {
      args.id("block", look.id("block", null));
    }
    return args.build();
  }

  /** The smoke screen filling a cloud of {@code radius} for {@code ticks}, tinted or block-dusted by {@code look}. */
  public static FxCue smokeCloud(double radius, int ticks, FxArgs look) {
    FxArgs.Builder args = FxArgs.builder().number("radius", radius).integer("ticks", ticks);
    Id ammo = look.id("ammo", null);
    Id block = look.id("block", ammo == null || GUNPOWDER.equals(ammo) ? null : ammo);
    if (block != null && AdaptApi.platform().host().items().isBlock(block)) {
      args.id("block", block);
    }
    if (look.has("tint")) {
      args.color("tint", look.color("tint", null));
    }
    if (look.has("height")) {
      args.number("height", look.number("height", 0D));
    }
    return new FxCue(StealthDeclarations.cue("smoke_cloud"), args.build());
  }

  /** A short laced layer over a cloud of {@code radius}, refreshed each pulse. */
  public static FxCue smokeLace(double radius, Rgb tint) {
    return new FxCue(StealthDeclarations.cue("smoke_cloud"), FxArgs.builder().number("radius", radius)
        .integer("ticks", 24).flag("overlay", true).color("tint", tint).build());
  }

  /** Plays the smoke screen of a smoke volume that {@code owner} opened at {@code center}. */
  public static void smokeScreen(ContentComponent owner, Loc center, double radius, int ticks, FxArgs look,
                                 PlayerRef cause) {
    Fx.cue(owner, center, smokeCloud(radius, ticks, look), FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause,
        (FxEmitter fallback) -> {
        });
  }

  /**
   * Opens {@code spec} at {@code center} as a smoke volume with its shell hidden and the smoke screen of
   * {@code radius} drawn in it for {@code ticks}, tinted or block-dusted by {@code look}; empty where fields do not
   * exist.
   */
  public static Optional<Field> openSmoke(ContentComponent owner, Loc center, FieldSpec.Builder spec, double radius,
                                          int ticks, FxArgs look, @Nullable PlayerRef cause) {
    FieldPort fields = FieldPort.current();
    if (!fields.available()) {
      return Optional.empty();
    }
    Optional<Field> field = fields.open(center, spec.args(shellless(look)).build());
    field.ifPresent((Field opened) -> smokeScreen(owner, center, radius, ticks, look, cause));
    return field;
  }

  /** As {@link #openSmoke}, for a volume carried by {@code carrier}: the smoke screen follows it and ends with it. */
  public static Optional<Field> attachSmoke(ContentComponent owner, EntityRef carrier, FieldSpec.Builder spec,
                                            double radius, int ticks, FxArgs look, @Nullable PlayerRef cause) {
    FieldPort fields = FieldPort.current();
    if (!fields.available()) {
      return Optional.empty();
    }
    Optional<Field> field = fields.attach(carrier, spec.args(shellless(look)).build());
    if (field.isPresent()) {
      FxAttach screen = Fx.attach(owner, carrier, smokeCloud(radius, ticks, look), FxKind.AESTHETIC, cause);
      if (screen.active()) {
        AdaptApi.scheduler().runEntity(carrier, screen::end, ticks, screen::end);
      }
    }
    return field;
  }

  /** The effect that hides: the registered veil where it exists, else invisibility. */
  public static Id hide() {
    return UnarmedFx.registered() ? AdaptIds.Effects.VEIL : INVISIBILITY;
  }

  /** Whether the creature is hidden by the veil or by plain invisibility. */
  public static boolean veiled(LivingRef living) {
    return living.hasEffect(AdaptIds.Effects.VEIL) || living.hasEffect(INVISIBILITY);
  }

  /** Gives the creature the registered veil for {@code ticks}; false where the veil is not registered content. */
  public static boolean veil(LivingRef living, int ticks) {
    return UnarmedFx.effect(living, AdaptIds.Effects.VEIL, ticks, 0);
  }

  /** A block outline for {@code viewer} alone, seen through walls; false where the viewer's client draws no marks. */
  public static boolean box(String channel, PlayerRef viewer, BlockRef block, Rgb color, int ticks) {
    return MarkPort.current().box(channel, block.x() + ":" + block.y() + ":" + block.z(), viewer,
        Loc.of(block.location().world(), new Vec3(block.x(), block.y(), block.z())), new Vec3(1D, 1D, 1D),
        outline(color), ticks);
  }

  /**
   * Cue arguments reaching from {@code at}, where the cue plays, to {@code toward}: the offset as {@code dx}, {@code dy},
   * {@code dz} and its midpoint as {@code hx}, {@code hy}, {@code hz}; zero across worlds.
   */
  public static FxArgs.Builder toward(Loc at, Loc toward) {
    Vec3 offset = at.sameWorld(toward) ? toward.position().subtract(at.position()) : new Vec3(0D, 0D, 0D);
    return FxArgs.builder().number("dx", offset.x()).number("dy", offset.y()).number("dz", offset.z())
        .number("hx", offset.x() * 0.5D).number("hy", offset.y() * 0.5D).number("hz", offset.z() * 0.5D);
  }

  /** An outline style in {@code color} seen through walls. */
  public static MarkStyle outline(Rgb color) {
    return MarkStyle.outline(color).seenThroughWalls();
  }

  /** Leave a small puff where the swap started. Only the swapper hears the landing. */
  public static void swapped(ContentComponent owner, PlayerRef player, Loc from, Loc to) {
    Fx.cue(owner, from.add(0, 1D, 0), FxCue.of(StealthDeclarations.cue("swap")), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.SMOKE, 2, 0, -0.78D, 0, 0.09D, 0.005D)
            .sound(Sounds.BLOCK_WOOL_STEP, 0.32F, 0.72F));
    Fx.now(owner, to, FxPriority.TRANSITION, FxKind.AESTHETIC, player).only(player)
        .sound(Sounds.BLOCK_WOOL_STEP, 0.2F, 1.08F);
    stepPulse(player);
  }

  /** Vanilla smoke for one half-second of a screen. Larger clouds spread the same few puffs further apart. */
  public static void smokePulse(FxEmitter fx, double radius) {
    fx.particle(Particles.LARGE_SMOKE, 4, 0, 0.4D, 0, radius * 0.29D, 0.005D);
  }

  /** One shade vignette pulse on {@code player}'s screen for a swap or a Shadow Step; it never replaces a held view. */
  public static void stepPulse(PlayerRef player) {
    ScreenPort.current().play(player, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_VIGNETTE, STEP_PULSE_STRENGTH,
        STEP_PULSE_IN_TICKS, STEP_PULSE_HOLD_TICKS, STEP_PULSE_OUT_TICKS, null).color(SHADE));
  }

  /**
   * Moves {@code player} onto {@code to} as a client-predicted blink the server checks; false where movement is not
   * predicted or {@code to} is in another world, and the caller teleports as before.
   */
  public static boolean blink(PlayerRef player, Loc to) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available() || !player.location().sameWorld(to)) {
      return false;
    }
    motion.grant(player, StealthDeclarations.BLINK_KERNEL, MotionTuning.ofLevel(1));
    motion.charge(player, StealthDeclarations.BLINK_KERNEL, 1, 0, to.position());
    return true;
  }
}
