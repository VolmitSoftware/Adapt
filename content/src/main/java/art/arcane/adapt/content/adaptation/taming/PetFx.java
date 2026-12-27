package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Taming's modded visuals: what a pet carries in its mouth, collars and role marks, and the recall at both ends. */
public final class PetFx {
  private static final Id RECALL_CHANNEL = Id.adapt("taming/recall");
  private static final int RECALL_TICKS = 20;
  private static final double RING_HEIGHT = 0.2D;
  private static final double WOLF_HEIGHT = 0.85D;
  private static final double CARRY_REACH = 48D;
  /** Longer than any trip home; {@link #release} ends it sooner. */
  private static final int CARRY_TICKS = 1_200;
  private static final int CARRY_EASE = 3;
  private static final double RIFT_HEIGHT = 0.5D;
  private static final int MAX_TRAIL_STEPS = 12;
  private static final Map<UUID, DisplayRig> MOUTHS = new ConcurrentHashMap<>();

  private PetFx() {
  }

  /** Shows {@code item} in the pet's mouth for everyone tracking it; false where layers are not drawn. */
  public static boolean carry(EntityRef pet, ItemRef item) {
    return GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_MOUTH).item(item.copyWithAmount(1)));
  }

  /** As {@link #carry(EntityRef, ItemRef)}; where layers are not drawn the item itself rides at the pet's muzzle. */
  public static void carry(ContentComponent owner, EntityRef pet, ItemRef item) {
    if (carry(pet, item)) {
      return;
    }
    Loc at = pet.location();
    DisplayRig rig = DisplayRig.open(owner, at, CARRY_REACH, CARRY_TICKS, FxKind.FUNCTIONAL, null, (PlayerRef viewer) -> true);
    ItemDisplayRef held = rig == null ? null : rig.item(item, muzzle(pet, at), Billboard.FIXED, null);
    if (held == null) {
      if (rig != null) {
        rig.close();
      }
      return;
    }
    DisplayRig before = MOUTHS.put(pet.uuid(), rig);
    if (before != null) {
      before.close();
    }
    rig.reveal();
    hold(rig, held, pet);
  }

  private static void hold(DisplayRig rig, ItemDisplayRef held, EntityRef pet) {
    rig.later(1, () -> {
      if (!pet.isValid() || !pet.location().sameWorld(rig.anchor())) {
        MOUTHS.remove(pet.uuid(), rig);
        rig.close();
        return;
      }
      rig.pose(held, muzzle(pet, rig.anchor()), CARRY_EASE);
      hold(rig, held, pet);
    });
  }

  /** The spot at the pet's muzzle where a carried item is held, scaled from a wolf to the pet. */
  public static Loc muzzle(EntityRef pet) {
    Loc at = pet.location();
    double size = pet.height() / WOLF_HEIGHT;
    return at.add(Vec3.fromRotation(at.yaw(), 0F).multiply(0.72D * size)).add(0D, 0.46D * size, 0D);
  }

  /** The item laid crosswise at the pet's muzzle, seen from {@code anchor}; sized for a wolf and scaled to the pet. */
  static Transform muzzle(EntityRef pet, Loc anchor) {
    double size = pet.height() / WOLF_HEIGHT;
    Vec3 forward = Vec3.fromRotation(pet.location().yaw(), 0F);
    Vec3 up = new Vec3(0D, 1D, 0D);
    Vec3 tilt = up.subtract(forward).normalize();
    Vec3 face = up.add(forward).normalize();
    Quat turn = DisplayRig.multiply(DisplayRig.basis(tilt.cross(face), tilt, face), Quat.axisAngle(0F, 0F, 1F, (float) (-Math.PI / 4D)));
    Vec3 spot = muzzle(pet).position().subtract(anchor.position());
    return new Transform(spot, turn, new Vec3(0.5D * size, 0.5D * size, 0.5D * size), Quat.IDENTITY);
  }

  /** Clears whatever the pet was shown carrying. */
  public static void release(EntityRef pet) {
    GuardFx.hide(pet, TamingDeclarations.LAYER_MOUTH);
    DisplayRig held = MOUTHS.remove(pet.uuid());
    if (held != null) {
      held.close();
    }
  }

  /**
   * Keeps a ground ring field of {@code radius} on the owner, drawn by the {@code look} cue and brightening under
   * each pet inside; false where fields do not exist and the caller draws its own ring.
   */
  public static boolean ring(Map<UUID, Field> rings, PlayerRef owner, double radius, Id look) {
    FieldPort port = FieldPort.current();
    if (!port.available()) {
      return false;
    }
    Field field = rings.get(owner.uuid());
    if (field != null && field.active()) {
      if (Math.abs(field.radius() - radius) > 1.0E-3D) {
        field.resize(radius);
      }
      return true;
    }
    FieldSpec spec = FieldSpec.builder(AdaptIds.EntityStyles.FIELD, radius).shape(FieldSpec.Shape.CYLINDER, RING_HEIGHT)
        .owner(owner).args(FxArgs.builder().id("look", look).build()).build();
    Optional<Field> opened = port.attach(owner, spec);
    opened.ifPresent((Field ring) -> rings.put(owner.uuid(), ring));
    return opened.isPresent();
  }

  public static void closeRing(Map<UUID, Field> rings, UUID owner) {
    Field field = rings.remove(owner);
    if (field != null) {
      field.close();
    }
  }

  public static void closeRings(Map<UUID, Field> rings) {
    rings.values().forEach(Field::close);
    rings.clear();
  }

  /** The offset from {@code from} to {@code to} as the cue numbers {@code dx}, {@code dy} and {@code dz}. */
  public static FxArgs span(Loc from, Loc to) {
    if (!from.sameWorld(to)) {
      return FxArgs.builder().build();
    }
    Vec3 offset = to.position().subtract(from.position());
    return FxArgs.builder().number("dx", offset.x()).number("dy", offset.y()).number("dz", offset.z()).build();
  }

  /** A collar layer in {@code tint} that marks a creature as bonded. */
  public static boolean collar(EntityRef creature, Rgb tint) {
    return GuardFx.layer(creature, LayerSpec.of(TamingDeclarations.LAYER_COLLAR).tint(tint));
  }

  /** A dim pip over a pet Last Breath already saved, for its owner alone, while that pet's save recharges. */
  public static boolean breathSpent(EntityRef pet, PlayerRef owner, int ticks) {
    return GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_BREATH_SPENT).value(1).forTicks(ticks).onlyFor(owner));
  }

  /** A marker over the pet for its owner alone; {@code role} picks the marker. */
  public static boolean role(EntityRef pet, PlayerRef owner, int role, int ticks) {
    return GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_ROLE).value(role).forTicks(ticks).onlyFor(owner));
  }

  /**
   * A pet dissolving at {@code from} and re-forming at {@code to}: the far end is held by an anchor where anchors
   * exist, so it plays even when only that end is loaded. {@code fallback} draws the near end for other viewers.
   */
  public static void recall(ContentComponent owner, Loc from, Loc to, Id cue, @Nullable PlayerRef cause,
                            Consumer<FxEmitter> fallback) {
    FxArgs args = FxArgs.builder().vector("to", to.position()).build();
    GuardFx.cue(owner, from, cue, args, FxPriority.TRANSITION, cause, fallback);
    arrive(to, cue);
  }

  /**
   * A pet torn from {@code from} to {@code to} through the rift; {@code trail} marks the way between. The fallback
   * draws the far end itself, since only modded servers have the anchor that holds it.
   */
  public static void rift(ContentComponent owner, Loc from, Loc to, boolean trail, @Nullable PlayerRef cause) {
    FxArgs.Builder args = FxArgs.builder().vector("to", to.position());
    if (trail) {
      args.flag("trail", true);
    }
    GuardFx.cue(owner, from, TamingDeclarations.CUE_RIFT_TEAR, args.build(), FxPriority.TRANSITION, cause, (FxEmitter emitter) -> {
      Loc landing = to.add(0D, RIFT_HEIGHT, 0D);
      emitter.particle(Particles.REVERSE_PORTAL, 24, 0D, 0D, 0D, 0.3D, 0.05D).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.35F, 1.3F);
      if (trail) {
        Vec3 path = landing.position().subtract(from.position());
        int steps = Math.min(MAX_TRAIL_STEPS, (int) Math.ceil(path.length()));
        for (int step = 1; step < steps; step++) {
          Vec3 at = path.multiply(step / (double) steps);
          emitter.particle(Particles.REVERSE_PORTAL, 4, at.x(), at.y(), at.z(), 0.15D, 0.02D);
        }
      }
      Fx.now(owner, landing, FxPriority.TRANSITION, FxKind.AESTHETIC, cause)
          .particle(Particles.REVERSE_PORTAL, 24, 0D, 0D, 0D, 0.3D, 0.05D).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1F);
    });
    arrive(to, TamingDeclarations.CUE_RIFT_TEAR);
  }

  /** The re-forming end of a recall, held by an anchor where anchors exist. */
  public static void arrive(Loc at, Id cue) {
    AnchorPort anchors = AnchorPort.current();
    if (anchors.available()) {
      anchors.place(at, new AnchorSpec(RECALL_CHANNEL, at.blockPos().toString(),
          new FxCue(cue, FxArgs.builder().flag("arrive", true).build()), RECALL_TICKS, false));
    }
  }
}
