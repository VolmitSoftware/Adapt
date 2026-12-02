package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** Taming's modded visuals: what a pet carries in its mouth, collars and role marks, and the recall at both ends. */
public final class PetFx {
  private static final Id RECALL_CHANNEL = Id.adapt("taming/recall");
  private static final int RECALL_TICKS = 20;
  private static final double RING_HEIGHT = 0.2D;

  private PetFx() {
  }

  /** Shows {@code item} in the pet's mouth for everyone tracking it; false where layers are not drawn. */
  public static boolean carry(EntityRef pet, ItemRef item) {
    return GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_MOUTH).item(item.copyWithAmount(1)));
  }

  /** Clears whatever the pet was shown carrying. */
  public static void release(EntityRef pet) {
    GuardFx.hide(pet, TamingDeclarations.LAYER_MOUTH);
    GuardFx.hide(pet, TamingDeclarations.LAYER_ORBS);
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

  /** The re-forming end of a recall, held by an anchor where anchors exist. */
  public static void arrive(Loc at, Id cue) {
    AnchorPort anchors = AnchorPort.current();
    if (anchors.available()) {
      anchors.place(at, new AnchorSpec(RECALL_CHANNEL, at.blockPos().toString(),
          new FxCue(cue, FxArgs.builder().flag("arrive", true).build()), RECALL_TICKS, false));
    }
  }
}
