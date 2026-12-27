package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A mace dive: heavier gravity, less air drag and extra downward speed each tick until the player lands, trailing one
 * vapour cone from its first refresh until it ends. The dive maps belong to the owning adaptation, and the attribute
 * slots carry its name.
 */
public final class KineticsDive {
  public static final List<PlatformNeed> NEEDS = List.of(PlatformNeed.nativeAttribute(Attributes.GRAVITY));
  private static final String SLOT_GRAVITY = "dive-gravity";
  private static final String SLOT_DRAG = "dive-drag";
  private static final int REFRESH_TICKS = 8;
  /** How far behind the diver onlookers see the fall; the cone stays this long after the landing. */
  static final int ONLOOKER_LAG_TICKS = 4;

  private final Adaptation<?> owner;
  private final Map<UUID, Boolean> diveMarked;
  private final Map<UUID, Integer> acceleratedAtTick;
  private final Map<UUID, FxAttach> meteors;

  public KineticsDive(Adaptation<?> owner, Map<UUID, Boolean> diveMarked, Map<UUID, Integer> acceleratedAtTick,
                      Map<UUID, FxAttach> meteors) {
    this.owner = owner;
    this.diveMarked = diveMarked;
    this.acceleratedAtTick = acceleratedAtTick;
    this.meteors = meteors;
  }

  /** How hard one dive pulls the player down. */
  public record Pull(double gravityBoost, double dragCut, double acceleration, double terminalFallSpeed) {
  }

  /**
   * Keeps the dive going for a few more ticks; true only on the first refresh of a dive. A player who holds on to a
   * wall is not pulled: the dive ends there.
   */
  public boolean refresh(PlayerRef p, Pull pull) {
    if (AgilityWallLatch.holds(p)) {
      end(p);
      return false;
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.applyTimed(p, owner.getId().toString(), SLOT_GRAVITY, Attributes.GRAVITY, pull.gravityBoost(), AttributeOperation.ADD_MULTIPLIED_TOTAL, REFRESH_TICKS);
    if (attributeExists(Attributes.AIR_DRAG_MODIFIER)) {
      attributes.applyTimed(p, owner.getId().toString(), SLOT_DRAG, Attributes.AIR_DRAG_MODIFIER, -pull.dragCut(), AttributeOperation.ADD_MULTIPLIED_TOTAL, REFRESH_TICKS);
    }
    accelerate(p, pull);
    if (!meteors.containsKey(p.uuid())) {
      openMeteor(p, pull.terminalFallSpeed());
    }
    return diveMarked.putIfAbsent(p.uuid(), Boolean.TRUE) == null;
  }

  /** One vapour cone for the whole dive; viewers without cues get a single cloud puff at its start. */
  private void openMeteor(PlayerRef p, double cap) {
    FxAttach meteor = Fx.attach(owner, p, new FxCue(KineticsMotionIds.CUE_METEOR, FxArgs.builder().number("cap", cap).build()),
        FxKind.AESTHETIC, p);
    meteors.put(p.uuid(), meteor);
    if (!meteor.active()) {
      Fx.now(owner, p.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p)
          .particle(Particles.CLOUD, 2, 0, 1.25D, 0, 0.65D * 0.24D, 0.012D);
    }
  }

  private void endMeteor(PlayerRef p) {
    FxAttach meteor = meteors.remove(p.uuid());
    if (meteor != null) {
      meteor.end();
    }
  }

  /** Leaves the cone on the diver until onlookers have seen the landing too. */
  private void landMeteor(PlayerRef p) {
    FxAttach meteor = meteors.remove(p.uuid());
    if (meteor != null && !AdaptApi.scheduler().runEntity(p, meteor::end, ONLOOKER_LAG_TICKS, meteor::end)) {
      meteor.end();
    }
  }

  /** Ends every vapour cone, for an owner that is going away. */
  public void endMeteors() {
    for (FxAttach meteor : meteors.values()) {
      meteor.end();
    }
    meteors.clear();
  }

  public void end(PlayerRef p) {
    landMeteor(p);
    if (diveMarked.isEmpty() && acceleratedAtTick.isEmpty()) {
      return;
    }

    UUID id = p.uuid();
    boolean hadDiveState = diveMarked.remove(id) != null;
    if (acceleratedAtTick.remove(id) != null) {
      hadDiveState = true;
    }
    if (hadDiveState) {
      release(p);
      MotionGrant.of(KineticsMotionIds.KERNEL_METEOR).charge(p, 0, 0);
    }
  }

  /** Stops the dive's pull and its vapour cone; a later refresh starts both again. */
  public void release(PlayerRef p) {
    endMeteor(p);
    if (diveMarked.containsKey(p.uuid())) {
      MotionGrant.of(KineticsMotionIds.KERNEL_METEOR).charge(p, 0, 0);
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.remove(p, owner.getId().toString(), SLOT_GRAVITY, Attributes.GRAVITY);
    if (attributeExists(Attributes.AIR_DRAG_MODIFIER)) {
      attributes.remove(p, owner.getId().toString(), SLOT_DRAG, Attributes.AIR_DRAG_MODIFIER);
    }
  }

  private void accelerate(PlayerRef p, Pull pull) {
    if (MotionGrant.live()) {
      MotionGrant kernel = MotionGrant.of(KineticsMotionIds.KERNEL_METEOR);
      kernel.sync(p, owner.getId(), new MotionTuning(1, Map.of(
          "accel", Math.min(2D, Math.max(0D, pull.acceleration())),
          "cap", Math.min(10D, Math.max(0D, pull.terminalFallSpeed())))));
      if (kernel.state(p).charges() < 1) {
        kernel.charge(p, 1, 0);
      }
      return;
    }
    int currentTick = p.ticksLived();
    Integer previousTick = acceleratedAtTick.put(p.uuid(), currentTick);
    if (!shouldAccelerateAtTick(previousTick, currentTick)) {
      return;
    }

    Vec3 velocity = p.velocity();
    double acceleratedY = acceleratedDownwardVelocity(velocity.y(), pull.acceleration(), pull.terminalFallSpeed());
    if (acceleratedY < velocity.y()) {
      p.setVelocity(new Vec3(velocity.x(), acceleratedY, velocity.z()));
    }
  }

  static double acceleratedDownwardVelocity(double currentY, double acceleration, double terminalFallSpeed) {
    if (!Double.isFinite(currentY) || currentY >= 0D) {
      return currentY;
    }

    double safeAcceleration = Double.isFinite(acceleration) ? Math.min(2D, Math.max(0D, acceleration)) : 0D;
    double safeTerminal = Double.isFinite(terminalFallSpeed) ? Math.min(10D, Math.max(0D, terminalFallSpeed)) : 0D;
    if (safeAcceleration <= 0D || safeTerminal <= 0D || currentY <= -safeTerminal) {
      return currentY;
    }
    return Math.max(-safeTerminal, currentY - safeAcceleration);
  }

  static boolean shouldAccelerateAtTick(Integer previousTick, int currentTick) {
    return previousTick == null || previousTick != currentTick;
  }

  private static boolean attributeExists(Id attribute) {
    return AdaptApi.platform().host().registries().exists(RegistryKind.ATTRIBUTE, attribute);
  }
}
