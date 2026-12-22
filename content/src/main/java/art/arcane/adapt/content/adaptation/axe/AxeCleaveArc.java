package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The frontal swing arc shared by Cleave and Sundering Cleave. Targets struck by the arc are marked for a moment so the
 * damage the arc deals does not start another arc.
 */
public final class AxeCleaveArc {
  private static final long CLEAVE_MARK_MS = 250L;
  /** Height of the swing band over the feet. */
  public static final double WAIST = 0.9D;
  static final double MIN_REACH = 2D;
  static final double MAX_REACH = 6D;
  private final Map<UUID, Long> cleaving = new ConcurrentHashMap<>();
  private final Adaptation<?> owner;
  private final BooleanSupplier ignorePassiveMobs;

  /** {@code ignorePassiveMobs} is read again when each scheduled hit lands. */
  public AxeCleaveArc(Adaptation<?> owner, BooleanSupplier ignorePassiveMobs) {
    this.owner = owner;
    this.ignorePassiveMobs = ignorePassiveMobs;
  }

  /** True while the entity is taking damage from an arc this owner started. */
  public boolean isCleaving(UUID entityId, long now) {
    Long marked = cleaving.get(entityId);
    return marked != null && marked > now;
  }

  /** Living entities around the primary target inside the player's frontal cone, up to {@code cap}. */
  public List<LivingRef> targets(PlayerRef p, LivingRef primary, double radius, double halfArcDegrees, int cap,
                                 boolean includePlayers, boolean ignorePassive) {
    double cosHalf = Math.cos(Math.toRadians(halfArcDegrees));
    Loc origin = p.eyeLocation();
    Vec3 look = origin.direction().normalize();
    List<LivingRef> targets = new ArrayList<>();
    for (EntityRef nearby : primary.world().nearbyEntities(primary.location().position(), radius, radius, radius)) {
      if (targets.size() >= cap) {
        break;
      }
      if (!(nearby instanceof LivingRef target) || target.uuid().equals(p.uuid()) || target.uuid().equals(primary.uuid())
          || target.has(EntityTrait.ARMOR_STAND)) {
        continue;
      }
      if ((!includePlayers && target instanceof PlayerRef)
          || !AdaptationDamageTargets.allows(target, ignorePassive) || !owner.canDamageTarget(p, target)) {
        continue;
      }

      Vec3 to = target.location().add(0D, target.height() * 0.5D, 0D).position().subtract(origin.position());
      double distance = to.length();
      if (distance < 1.0E-4D) {
        continue;
      }
      if (look.dot(to.multiply(1D / distance)) < cosHalf) {
        continue;
      }

      targets.add(target);
    }
    return targets;
  }

  /**
   * Marks the target and deals the arc damage on its thread, checking protection again first. {@code onDamaged} runs
   * there after the damage.
   */
  public void strike(LivingRef target, PlayerRef attacker, double damage, long now, Consumer<LivingRef> onDamaged) {
    UUID id = target.uuid();
    cleaving.put(id, now + CLEAVE_MARK_MS);
    boolean scheduled = AdaptApi.scheduler().runEntity(target, () -> {
      try {
        if (target.isValid() && !target.isDead() && !owner.isProtectedFriendly(attacker, target)
            && AdaptationDamageTargets.allows(target, ignorePassiveMobs.getAsBoolean())) {
          AbilityDamage.deal(target, damage, attacker);
          onDamaged.accept(target);
        }
      } finally {
        cleaving.remove(id);
      }
    });
    if (!scheduled) {
      cleaving.remove(id);
    }
  }

  public void prune(long now) {
    cleaving.entrySet().removeIf((Map.Entry<UUID, Long> entry) -> entry.getValue() <= now);
  }

  public void clear() {
    cleaving.clear();
  }

  /**
   * The swing band a capable client draws, anchored at the swinger's feet: {@code yaw} is the look yaw, the centre of
   * the arc, {@code span} its full width, {@code reach} how far out it runs and {@code left} a left main arm.
   */
  public static FxCue cue(Id id, Vec3 look, boolean leftHanded, double reach, double halfArcDegrees, int hits) {
    return new FxCue(id, FxArgs.builder()
        .number("yaw", yaw(look))
        .number("span", halfArcDegrees * 2D)
        .number("reach", reach)
        .integer("hits", hits)
        .flag("left", leftHanded)
        .build());
  }

  /** Minecraft yaw, in degrees, of {@code look}: 0 along +Z, 90 along -X. */
  static double yaw(Vec3 look) {
    return Math.toDegrees(Math.atan2(-look.x(), look.z()));
  }

  /**
   * How far the band runs: the farthest struck target's level distance from {@code feet}, primary included, plus half
   * a block, kept within 2 to 6.
   */
  public static double reach(Loc feet, LivingRef primary, List<LivingRef> struck) {
    double farthest = level(feet, primary);
    for (LivingRef target : struck) {
      farthest = Math.max(farthest, level(feet, target));
    }
    return Math.max(MIN_REACH, Math.min(MAX_REACH, farthest + 0.5D));
  }

  private static double level(Loc feet, LivingRef target) {
    Vec3 at = target.location().position();
    double dx = at.x() - feet.x();
    double dz = at.z() - feet.z();
    return Math.sqrt(dx * dx + dz * dz);
  }

  /** The level unit vector of {@code look}, +Z when looking straight up or down. */
  public static Vec3 level(Vec3 look) {
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  /** The level direction of the band's head, the off-hand end of an arc of {@code halfArcDegrees} round {@code look}. */
  public static Vec3 head(Vec3 look, boolean leftHanded, double halfArcDegrees) {
    Vec3 ahead = level(look);
    Vec3 main = new Vec3(-ahead.z(), 0D, ahead.x()).multiply(leftHanded ? -1D : 1D);
    double half = Math.toRadians(halfArcDegrees);
    return ahead.multiply(Math.cos(half)).subtract(main.multiply(Math.sin(half)));
  }

  /** The particle arc for players without the band: {@code points} along the real reach and span, waist high at the feet. */
  public static void fallbackArc(FxEmitter fx, ParticleSpec particle, Vec3 look, double reach, double halfArcDegrees, int points) {
    Vec3 ahead = level(look);
    double start = Math.atan2(ahead.z(), ahead.x()) - Math.toRadians(halfArcDegrees);
    fx.arc(particle, reach, points, start, Math.toRadians(halfArcDegrees * 2D), WAIST);
  }
}
