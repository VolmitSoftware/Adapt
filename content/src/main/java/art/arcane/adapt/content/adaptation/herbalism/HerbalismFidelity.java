package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** Herbalism's calls into the modded fidelity ports that Excavation's kit does not cover. */
public final class HerbalismFidelity {
  public static final Id SKILL = Id.adapt("herbalism");
  /** Extra tick rate a growth pulse gives a block while it lasts. */
  public static final double GROWTH_FACTOR = 24D;
  /** How long one growth stage's acceleration lasts. */
  public static final int TICKS_PER_STAGE = 40;

  private HerbalismFidelity() {
  }

  public static Id cueId(String name) {
    return Id.adapt("herbalism/" + name);
  }

  static {
    LayerLook.declare(cueId("leaf_tuft"), LayerLook.tint(Id.minecraft("oak_leaves"), 0xCC5A9A3A));
    LayerLook.declare(cueId("root_ring"), LayerLook.tint(Id.minecraft("rooted_dirt"), 0xCCFFFFFF));
    LayerLook.declare(cueId("root_tendrils"), LayerLook.tint(Id.minecraft("rooted_dirt"), 0xCCFFFFFF));
    LayerLook.declare(cueId("vine_wrap"), LayerLook.tint(Id.minecraft("vine"), 0xE05A9A3A));
    LayerLook.declare(cueId("warm_flush"), LayerLook.aura(0xFF9A5A));
  }

  public static void cue(ContentComponent owner, Loc at, String name, FxArgs args, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cueId(name), args), priority, kind, cause, fallback);
  }

  public static void cue(ContentComponent owner, EntityRef at, String name, FxArgs args, FxPriority priority,
                         FxKind kind, @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cueId(name), args), priority, kind, cause, fallback);
  }

  /** Whether growth runs on the block's own random ticks instead of written ages. */
  public static boolean realGrowth() {
    return TimePort.current().blocksAvailable();
  }

  /** Gives {@code block} random ticks worth {@code stages} growth stages; false where unsupported or exempt. */
  public static boolean grow(BlockRef block, int stages) {
    TimePort port = TimePort.current();
    return port.blocksAvailable() && !port.exempt(block)
        && port.accelerate(block, GROWTH_FACTOR, Math.max(1, stages) * TICKS_PER_STAGE);
  }

  /** Shows Herbalism layer {@code name} on {@code entity}. */
  public static boolean layer(EntityRef entity, String name, @Nullable Rgb tint, int ticks) {
    LayerPort port = LayerPort.current();
    if (!port.available()) {
      return false;
    }
    LayerSpec spec = LayerSpec.of(cueId(name)).forTicks(ticks);
    return port.show(entity, tint == null ? spec : spec.tint(tint));
  }
}
