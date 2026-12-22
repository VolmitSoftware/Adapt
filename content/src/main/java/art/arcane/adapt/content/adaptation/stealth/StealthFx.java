package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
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
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** What the Stealth abilities share on a platform with registered content: the veil, smoke looks and shade colours. */
public final class StealthFx {
  private static final Id GUNPOWDER = Id.minecraft("gunpowder");
  private static final Id BLACK_WOOL = Id.minecraft("black_wool");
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

  /**
   * {@code cue} for {@code player}'s own client alone, ended after {@code ticks}; {@code fallback} runs instead when their
   * client cannot draw it.
   */
  public static void ownCue(ContentComponent owner, PlayerRef player, FxCue cue, int ticks, Runnable fallback) {
    FxAttach shown = Fx.attachOwn(owner, player, cue, FxKind.AESTHETIC);
    if (!shown.active()) {
      fallback.run();
      return;
    }
    if (!AdaptApi.scheduler().runEntity(player, shown::end, ticks)) {
      shown.end();
    }
  }

  /** {@code player}'s hand side at waist height: where a held thing sits, a little to the right of the body. */
  public static Loc handSide(PlayerRef player) {
    Vec3 look = player.location().direction();
    Vec3 right = new Vec3(-look.z(), 0D, look.x());
    Vec3 side = right.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 0D) : right.normalize().multiply(0.35D);
    return player.location().add(side.x() + look.x() * 0.25D, 1.0D, side.z() + look.z() * 0.25D);
  }

  /** A smoke look laced with a potion of colour {@code potion}: the cloud leans toward it and drips it. */
  public static FxArgs smokePotion(Rgb potion) {
    return FxArgs.builder().color("potion", potion).build();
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

  /**
   * Field args that give a smoke volume the Stealth smoke body ({@code adapt:stealth/smoke_field}) for
   * {@code lifetime} ticks: the look's tint, ember, soul and potion carry over, the block comes from the look's block
   * or thrown ammo as in {@link #smokeCloud}, and no alpha is set.
   */
  public static FxArgs smokeArgs(FxArgs look, int lifetime) {
    FxArgs.Builder args = FxArgs.builder().id("look", StealthDeclarations.cue("smoke_field")).integer("ticks", lifetime);
    Id block = dustBlock(look);
    if (block != null) {
      args.id("block", block);
    }
    if (look.has("tint")) {
      args.color("tint", look.color("tint", null));
    }
    if (look.has("potion")) {
      args.color("potion", look.color("potion", null));
    }
    if (look.flag("ember")) {
      args.flag("ember", true);
    }
    if (look.flag("soul")) {
      args.flag("soul", true);
    }
    return args.build();
  }

  /** The two sounds of a wound: the muffled stab and the wool tearing. */
  public record WoundSounds(float stabVolume, float stabPitch, float woolVolume, float woolPitch) {
  }

  /**
   * A wound cue {@code cue} at the contact point on {@code target} facing {@code attacker}, sending the attacker's level
   * look as {@code direction}. Without cues: {@code smoke} puffs along the blow, {@code wool} black wool bits falling to
   * the target's feet and the same sounds; pack viewers get a small veil.
   */
  public static void wound(ContentComponent owner, Id cue, PlayerRef attacker, LivingRef target, WoundSounds sounds,
                           int smoke, int wool) {
    Loc at = FxAnchors.contact(target, attacker.location());
    Vec3 look = attacker.location().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    Vec3 direction = flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
    double floor = target.location().y();
    Fx.cue(owner, at, new FxCue(cue, FxArgs.builder().vector("direction", direction).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, attacker, (FxEmitter fallback) -> {
          fallback.trail(Particles.SMOKE, direction.x(), 0D, direction.z(), 0.4D, smoke)
              .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, sounds.stabVolume(), sounds.stabPitch())
              .sound(Sounds.BLOCK_WOOL_BREAK, sounds.woolVolume(), sounds.woolPitch());
          dropBlocks(owner, at, floor, direction, BLACK_WOOL, wool, 0.12D, 8, attacker);
        });
    pack(owner, at, attacker, PackLook.VEIL_SMALL, null, 0.5D, 6, null);
  }

  /**
   * For viewers without cues: {@code count} small displays of {@code block} leaving {@code at} along level
   * {@code away}, falling to {@code floorY} over {@code fallTicks}, resting 6 ticks and gone.
   */
  public static void dropBlocks(ContentComponent owner, Loc at, double floorY, Vec3 away, Id block, int count,
                                double scale, int fallTicks, @Nullable PlayerRef cause) {
    DisplayRig rig = count <= 0 ? null
        : DisplayRig.open(owner, at, 32D, fallTicks + 8, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Vec3 size = new Vec3(scale, scale, scale);
    Vec3 pivot = new Vec3(0.5D, 0.5D, 0.5D);
    double drop = floorY - at.y() + scale * 0.5D;
    List<BlockDisplayRef> pieces = new ArrayList<>();
    for (int index = 0; index < count; index++) {
      BlockDisplayRef piece = rig.block(block, DisplayRig.pinned(new Vec3(0D, 0D, 0D), Quat.IDENTITY, size, pivot), null);
      if (piece != null) {
        pieces.add(piece);
      }
    }
    rig.reveal();
    rig.later(1, () -> {
      for (int index = 0; index < pieces.size(); index++) {
        double angle = pieces.size() <= 1 ? 0D : (index / (pieces.size() - 1D) * 2D - 1D) * 0.5D;
        Vec3 out = new Vec3(away.x() * Math.cos(angle) - away.z() * Math.sin(angle), 0D,
            away.x() * Math.sin(angle) + away.z() * Math.cos(angle)).multiply(0.3D + 0.1D * index);
        rig.pose(pieces.get(index), DisplayRig.pinned(out.add(0D, drop, 0D), Quat.IDENTITY, size, pivot), fallTicks);
      }
    });
    rig.later(fallTicks + 6, rig::close);
  }

  /**
   * For viewers without cues: a thin pane of {@code block}, {@code size} blocks square and centred on {@code at}, turned
   * to face along level {@code facing}, gone after {@code ticks}; {@code then} runs as it goes.
   */
  public static void pane(ContentComponent owner, Loc at, Vec3 facing, Id block, double size, int ticks,
                          @Nullable PlayerRef cause, @Nullable Runnable then) {
    DisplayRig rig = DisplayRig.open(owner, at, 32D, ticks + 1, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) Math.atan2(facing.x(), facing.z()));
    rig.block(block, DisplayRig.pinned(new Vec3(0D, 0D, 0D), turn, new Vec3(size, size, 0.04D),
        new Vec3(0.5D, 0.5D, 0.5D)), null);
    rig.reveal();
    rig.later(ticks, () -> {
      rig.close();
      if (then != null) {
        then.run();
      }
    });
  }

  /**
   * For pack viewers without cues, {@code only} alone when set: one baked {@code look} of {@code size} blocks at
   * {@code at} for {@code ticks}, then fading.
   */
  public static void pack(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint,
                          double size, int ticks, @Nullable PlayerRef only) {
    PackScene scene = PackScene.open(owner, at, 48D, ticks + 12, FxKind.AESTHETIC, cause, 1D,
        (PlayerRef viewer) -> DisplayRig.fallbackViewer(viewer) && (only == null || viewer.uuid().equals(only.uuid())));
    if (scene == null) {
      return;
    }
    scene.part(look, tint, new Vec3(0D, 0D, 0D), new Vec3(size, size, size), Quat.IDENTITY, 0D);
    scene.show();
    scene.later(Math.max(1, ticks), () -> scene.end(4, 1D));
  }

  /** {@code base} with the smoke look keys {@code added} sets laid over it: ammo, block, tint, potion, ember and soul. */
  public static FxArgs mergeLook(FxArgs base, FxArgs added) {
    FxArgs.Builder merged = FxArgs.builder(base);
    for (String key : new String[]{"ammo", "block"}) {
      if (added.has(key)) {
        merged.id(key, added.id(key, null));
      }
    }
    for (String key : new String[]{"tint", "potion"}) {
      if (added.has(key)) {
        merged.color(key, added.color(key, null));
      }
    }
    for (String key : new String[]{"ember", "soul"}) {
      if (added.flag(key)) {
        merged.flag(key, true);
      }
    }
    return merged.build();
  }

  /**
   * A pellet bursting into a cloud of {@code radius}: its ring and puffs, dusted with the thrown block and sounding its
   * break sound when {@code ammo} is a block, else the gunpowder hiss.
   */
  public static FxCue pelletLand(double radius, @Nullable Id ammo) {
    FxArgs.Builder args = FxArgs.builder().number("radius", radius);
    Id block = dustBlock(ammo == null ? FxArgs.EMPTY : FxArgs.builder().id("ammo", ammo).build());
    if (block != null) {
      args.id("block", block);
      Id sound = AdaptApi.platform().host().items().blockState(block).breakSound();
      if (sound != null) {
        args.id("sound", sound);
      }
    }
    return new FxCue(StealthDeclarations.cue("pellet_land"), args.build());
  }

  /** The block a smoke look is dusted with: its own block, else thrown ammo other than gunpowder that is a block. */
  private static @Nullable Id dustBlock(FxArgs look) {
    Id ammo = look.id("ammo", null);
    Id block = look.id("block", ammo == null || GUNPOWDER.equals(ammo) ? null : ammo);
    return block != null && AdaptApi.platform().host().items().isBlock(block) ? block : null;
  }

  /** The smoke screen filling a cloud of {@code radius} for {@code ticks}, tinted or block-dusted by {@code look}. */
  public static FxCue smokeCloud(double radius, int ticks, FxArgs look) {
    FxArgs.Builder args = FxArgs.builder().number("radius", radius).integer("ticks", ticks);
    Id block = dustBlock(look);
    if (block != null) {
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
