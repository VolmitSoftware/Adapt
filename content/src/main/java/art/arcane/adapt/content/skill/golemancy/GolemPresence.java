package art.arcane.adapt.content.skill.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Artificer's Presence, the Golemancy masterwork perk: an owner's golems within range work and hit harder by one bonus
 * and wear the owner's beneficial potion effects, each for no longer than the owner still has it.
 */
public final class GolemPresence implements GolemWorkSpeed.Source {
  private static final String ID = "golemancy_presence";
  private static final int SHARE_GRACE_TICKS = 10;

  private final Predicate<PlayerRef> masterworked;
  private final Predicate<PlayerRef> capstone;
  private final Supplier<Tuning> tuning;
  private final Map<UUID, TaskHandle> pulses = new ConcurrentHashMap<>();

  public GolemPresence(Predicate<PlayerRef> masterworked, Predicate<PlayerRef> capstone, Supplier<Tuning> tuning) {
    this.masterworked = masterworked;
    this.capstone = capstone;
    this.tuning = tuning;
  }

  @Override
  public String id() {
    return ID;
  }

  @Override
  public double intervalMultiplier(GolemHandle handle) {
    return presentOwner(handle).isPresent() ? 1D / (1D + tuning.get().speedBonus()) : 1D;
  }

  /** The damage of a hit by {@code handle}'s golem: raised by the bonus while its owner is present. */
  public double damage(GolemHandle handle, double damage) {
    return presentOwner(handle).isPresent() ? damage * (1D + tuning.get().speedBonus()) : damage;
  }

  /** The golem's owner while they are online, masterworked Golemancy and stand within range of it in its world. */
  public Optional<PlayerRef> presentOwner(GolemHandle handle) {
    if (handle == null || handle.isRetired() || handle.isDormant()) {
      return Optional.empty();
    }
    PlayerRef owner = AdaptApi.players().find(handle.owner()).map(PlayerProfile::player).orElse(null);
    MobRef golem = handle.entity();
    return owner != null && golem != null && masterworked.test(owner) && within(owner.location(), golem.location(), range(owner, tuning.get()))
        ? Optional.of(owner) : Optional.empty();
  }

  /** Starts sharing effects for every online player who masterworked Golemancy and is not sharing yet. */
  public void sweep(Collection<PlayerProfile> online) {
    for (PlayerProfile profile : online) {
      PlayerRef player = profile.player();
      if (player != null && !pulses.containsKey(player.uuid()) && masterworked.test(player)) {
        start(player);
      }
    }
  }

  public void start(PlayerRef player) {
    UUID id = player.uuid();
    int period = Math.max(1, tuning.get().pulseTicks());
    pulses.computeIfAbsent(id, (UUID ignored) -> AdaptApi.scheduler().repeatEntity(player, () -> pulse(player), period, period,
        () -> pulses.remove(id)));
  }

  public void stop(UUID player) {
    TaskHandle task = pulses.remove(player);
    if (task != null) {
      task.cancel();
    }
  }

  public void stopAll() {
    for (UUID player : List.copyOf(pulses.keySet())) {
      stop(player);
    }
  }

  private void pulse(PlayerRef player) {
    if (!player.isOnline() || !masterworked.test(player)) {
      stop(player.uuid());
      return;
    }
    Tuning current = tuning.get();
    List<EffectInstance> shared = shared(player.effects(), AdaptApi.platform().host().registries(), current.pulseTicks() + SHARE_GRACE_TICKS);
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (shared.isEmpty() || registry.isEmpty()) {
      return;
    }
    Loc at = player.location();
    double range = range(player, current);
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef golem = handle.entity();
      if (golem == null || handle.isRetired() || handle.isDormant()) {
        continue;
      }
      AdaptApi.scheduler().runEntity(golem, () -> {
        if (golem.isValid() && !golem.isDead() && within(at, golem.location(), range)) {
          for (EffectInstance effect : shared) {
            golem.addEffect(effect);
          }
        }
      });
    }
  }

  /**
   * The beneficial effects of {@code effects} as a golem may wear them: never past {@code window} ticks and never past
   * the time the owner has left, so an effect leaves the golem soon after it leaves the owner.
   */
  public static List<EffectInstance> shared(Collection<EffectInstance> effects, RegistryLookup registries, int window) {
    List<EffectInstance> shared = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      if (effect.ambient() || registries.effectCategory(effect.type()) != EffectCategory.BENEFICIAL) {
        continue;
      }
      int ticks = effect.isInfinite() ? window : Math.min(window, effect.durationTicks());
      if (ticks > 0) {
        shared.add(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
      }
    }
    return shared;
  }

  /** How far {@code owner}'s presence reaches: the capstone range once they bought the capstone. */
  private double range(PlayerRef owner, Tuning current) {
    return capstone.test(owner) ? current.capstoneRange() : current.range();
  }

  private static boolean within(Loc owner, Loc golem, double range) {
    WorldRef ownerWorld = owner == null ? null : owner.world();
    WorldRef golemWorld = golem == null ? null : golem.world();
    return ownerWorld != null && golemWorld != null && ownerWorld.uid().equals(golemWorld.uid())
        && owner.distanceSquared(golem) <= range * range;
  }

  /**
   * @param range         blocks from the owner within which golems are present
   * @param capstoneRange the range once the owner bought the capstone
   * @param speedBonus    how much faster present golems work, and how much harder they hit, as a fraction
   * @param pulseTicks    ticks between effect shares
   */
  public record Tuning(double range, double capstoneRange, double speedBonus, int pulseTicks) {
  }
}
