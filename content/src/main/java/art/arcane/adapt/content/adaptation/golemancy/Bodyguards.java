package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The Mastery of Guardian Core and Bone Frame: a creature you hit near your guard golem or skeletal servant is slowed,
 * and those guards attack it.
 */
public final class Bodyguards {
  public static final Id ID = Id.adapt("golemancy/wardens");
  public static final List<Id> MEMBERS = List.of(GolemGuardianCore.ID, GolemBoneFrame.ID);

  private static final Map<UUID, Predicate<LivingRef>> WARDS = new ConcurrentHashMap<>();

  private Bodyguards() {
  }

  /** Guardian Intercept and Retaliate also cover what {@code warded} accepts for this owner; a later call replaces it. */
  public static void ward(UUID owner, Predicate<LivingRef> warded) {
    WARDS.put(Objects.requireNonNull(owner), Objects.requireNonNull(warded));
  }

  public static void unward(UUID owner) {
    WARDS.remove(owner);
  }

  /** The owner whose ward covers {@code entity}, or null. */
  static @Nullable UUID wardOwner(LivingRef entity) {
    if (WARDS.isEmpty() || entity == null) {
      return null;
    }
    for (Map.Entry<UUID, Predicate<LivingRef>> ward : WARDS.entrySet()) {
      if (!ward.getKey().equals(entity.uuid()) && ward.getValue().test(entity)) {
        return ward.getKey();
      }
    }
    return null;
  }

  /** The owner's awake Guardians within {@code radius} of {@code target}. */
  static List<GolemHandle> guardians(PlayerRef owner, LivingRef target, double radius) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    List<GolemHandle> near = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      if (GolemGuardianCore.awakeGuardian(handle) && golem != null && near(golem, target, radius)) {
        near.add(handle);
      }
    }
    return near;
  }

  /** The owner's skeletal servants within {@code radius} of {@code target}, once the owner learned Bone Frame. */
  static List<MobRef> skeletons(PlayerRef owner, LivingRef target, double radius) {
    if (!(AdaptApi.content().adaptation(GolemBoneFrame.ID).orElse(null) instanceof GolemBoneFrame frame) || frame.getActiveLevel(owner) <= 0) {
      return List.of();
    }
    List<MobRef> near = new ArrayList<>();
    for (MobRef servant : frame.pack().map((ServantPack pack) -> pack.servants(owner.uuid())).orElse(List.of())) {
      if (near(servant, target, radius)) {
        near.add(servant);
      }
    }
    return near;
  }

  /** Whether {@code target} is one of the owner's own golems or servants. */
  static boolean owned(PlayerRef owner, LivingRef target) {
    if (GolemancyRuntime.handle(target).map((GolemHandle handle) -> owner.uuid().equals(handle.owner())).orElse(false)) {
      return true;
    }
    return AdaptApi.content().adaptation(GolemBoneFrame.ID).orElse(null) instanceof GolemBoneFrame frame
        && frame.pack().map((ServantPack pack) -> pack.servants(owner.uuid()).stream()
        .anyMatch((MobRef servant) -> servant.uuid().equals(target.uuid()))).orElse(false);
  }

  private static boolean near(EntityRef guard, LivingRef target, double radius) {
    Loc at = guard.location();
    Loc to = target.location();
    return guard.isValid() && !guard.uuid().equals(target.uuid()) && at.world() != null && to.world() != null
        && at.world().uid().equals(to.world().uid()) && at.distanceSquared(to) <= radius * radius;
  }
}
