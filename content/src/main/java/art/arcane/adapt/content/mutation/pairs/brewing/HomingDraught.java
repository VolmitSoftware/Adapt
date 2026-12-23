package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.ranged.SeekTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Hunter, first ability: a splash potion you brewed bends in flight toward the nearest creature you
 * hurt in the last few seconds, or that is on your Blood Trail, inside a cone and range ahead of the bottle. It turns
 * gently onto players. It only steers the bottle; no extra potion is made.
 */
public final class HomingDraught extends PairAbility<HomingDraught.Config> {
  private static final Id SPLASH_POTION = Id.minecraft("splash_potion");
  private static final Id SNIFF = Id.minecraft("entity.fox.sniff");
  private static final SeekTrail.Colors THREAD = new SeekTrail.Colors(SkillMaterial.HUNTER_HIDE, SkillMaterial.HUNTER_BLOOD);
  private static final Map<UUID, Map<UUID, Long>> WOUNDED = new ConcurrentHashMap<>();
  private static final Map<UUID, Flight> FLIGHTS = new ConcurrentHashMap<>();

  public HomingDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().coneDegreesByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  static void forget(UUID player) {
    WOUNDED.remove(player);
    FLIGHTS.values().removeIf((Flight flight) -> flight.thrower.equals(player));
  }

  static void clear() {
    WOUNDED.clear();
    FLIGHTS.clear();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.causingEntity() instanceof PlayerRef hunter) || !(e.entity() instanceof LivingRef prey)
        || prey.uuid().equals(hunter.uuid()) || getActiveLevel(hunter) <= 0) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Map<UUID, Long> hurt = WOUNDED.computeIfAbsent(hunter.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    hurt.values().removeIf((Long until) -> until < now);
    hurt.put(prey.uuid(), now + getConfig().woundTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef potion = e.projectile();
    PlayerRef thrower = e.isCancelled() || !SPLASH_POTION.equals(potion.type()) ? null : Brews.brewerThrew(potion, potion.item());
    if (thrower == null || getActiveLevel(thrower) <= 0) {
      return;
    }
    FLIGHTS.put(potion.uuid(), new Flight(thrower.uuid()));
    AdaptApi.scheduler().runEntity(potion, () -> step(potion), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    FLIGHTS.remove(e.potion().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    FLIGHTS.remove(e.projectile().uuid());
  }

  /** One tick of a brewed bottle's flight: keep or pick its prey, turn toward it and come back next tick. */
  private void step(ProjectileRef potion) {
    Flight flight = FLIGHTS.get(potion.uuid());
    PlayerRef thrower = flight == null ? null : AdaptApi.platform().host().player(flight.thrower);
    int level = thrower == null ? 0 : getActiveLevel(thrower);
    if (flight == null || level <= 0 || !potion.isValid() || potion.isDead() || ++flight.ticks > getConfig().maxFlightTicks) {
      FLIGHTS.remove(potion.uuid());
      return;
    }
    LivingRef prey = pick(thrower, potion, level, flight);
    if (prey != null && lock(thrower, potion, prey, flight)) {
      double base = getConfig().turnDegreesPerTick * (prey instanceof PlayerRef ? getConfig().playerTurnRate : 1D);
      HeartseekerGuidance.trail(this, potion, Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), THREAD);
      HeartseekerGuidance.home(this, potion, prey, base, 1, potion.velocity().length());
    }
    AdaptApi.scheduler().runEntity(potion, () -> step(potion), 1L);
  }

  /** The nearest creature the thrower hurt or trails that lies inside the level's cone and range ahead of the bottle. */
  private @Nullable LivingRef pick(PlayerRef thrower, ProjectileRef potion, int level, Flight flight) {
    Vec3 heading = potion.velocity();
    if (heading.lengthSquared() < 1.0E-6D) {
      return null;
    }
    Set<UUID> hunted = hunted(thrower, flight);
    if (hunted.isEmpty()) {
      return null;
    }
    double range = byLevel(getConfig().rangeByLevel, level);
    double cos = Math.cos(Math.toRadians(byLevel(getConfig().coneDegreesByLevel, level)));
    Vec3 at = potion.location().position();
    Vec3 forward = heading.normalize();
    LivingRef best = null;
    double nearest = Double.MAX_VALUE;
    for (EntityRef entity : potion.world().nearbyEntities(at, range, range, range)) {
      if (!(entity instanceof LivingRef living) || !hunted.contains(living.uuid()) || !living.isValid() || living.isDead()
          || !TargetRules.harmable(this, thrower, living)) {
        continue;
      }
      Vec3 toward = living.location().add(0D, living.height() * 0.5D, 0D).position().subtract(at);
      double distance = toward.length();
      if (distance > range || distance < 1.0E-6D || (toward.multiply(1D / distance).dot(forward) < cos
          && !living.uuid().equals(flight.locked))) {
        continue;
      }
      if (distance < nearest) {
        nearest = distance;
        best = living;
      }
    }
    return best;
  }

  /** Creatures hurt by the thrower inside the wound window, plus those on their Blood Trail; refreshed every few ticks. */
  private Set<UUID> hunted(PlayerRef thrower, Flight flight) {
    long now = AdaptApi.clock().tick();
    if (flight.huntedAt == now - now % getConfig().refreshTicks && flight.hunted != null) {
      return flight.hunted;
    }
    Set<UUID> hunted = new HashSet<>();
    Map<UUID, Long> hurt = WOUNDED.get(thrower.uuid());
    if (hurt != null) {
      for (Map.Entry<UUID, Long> entry : hurt.entrySet()) {
        if (entry.getValue() >= now) {
          hunted.add(entry.getKey());
        }
      }
    }
    HunterBloodTrail trail = PairAbility.owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (trail != null) {
      for (LivingRef trailed : trail.trailed(thrower)) {
        hunted.add(trailed.uuid());
      }
    }
    StalkersTrail stalkers = HunterKit.stalkers(thrower);
    if (stalkers != null) {
      for (LivingRef trailed : stalkers.trailedBy(thrower, stalkers.getTrackingRange(stalkers.getActiveLevel(thrower)))) {
        hunted.add(trailed.uuid());
      }
    }
    flight.hunted = hunted;
    flight.huntedAt = now - now % getConfig().refreshTicks;
    return hunted;
  }

  /** Fires the ability once per bottle when it first picks prey; false while the bottle may not steer. */
  private boolean lock(PlayerRef thrower, ProjectileRef potion, LivingRef prey, Flight flight) {
    if (!flight.fired) {
      flight.fired = fire(thrower, prey, potion.location(), Mutations.farmed(thrower, prey), new Lock(potion, prey));
    }
    flight.locked = prey.uuid();
    return flight.fired;
  }

  @Override
  public Outcome run(BlockUse use) {
    Lock lock = context(Lock.class);
    if (lock == null) {
      return Outcome.MISSED;
    }
    Loc at = lock.potion().location();
    Rgb color = BrewFx.color(lock.potion().item());
    Vec3 body = lock.prey().location().add(0D, lock.prey().height() * 0.5D, 0D).position();
    cue(at, new FxCue(BrewingDeclarations.Cues.HOMING_DRAUGHT, FxArgs.builder().color("color", color).vector("to", body).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .line(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), body.x() - at.x(), body.y() - at.y(), body.z() - at.z(), 6)
            .sound(SNIFF, 0.25F, 1.2F));
    return Outcome.QUIET;
  }

  private static final class Flight {
    final UUID thrower;
    int ticks;
    boolean fired;
    @Nullable UUID locked;
    @Nullable Set<UUID> hunted;
    long huntedAt = -1L;

    Flight(UUID thrower) {
      this.thrower = thrower;
    }
  }

  private record Lock(ProjectileRef potion, LivingRef prey) {
  }

  @ConfigDescription("Splash potions you brewed curve in flight toward prey you have recently wounded or trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Half-angle of the cone ahead of the bottle that prey must lie in at levels 1, 2 and 3, in degrees.", impact = "Higher values catch prey farther off the throw line.")
    double[] coneDegreesByLevel = {20D, 25D, 30D};
    @ConfigDoc(value = "How far from the bottle prey can be at levels 1, 2 and 3, in blocks.", impact = "Higher values lock on from farther away.")
    double[] rangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "How much of the turn rate applies against players.", impact = "Lower values make players easier to dodge.")
    double playerTurnRate = 0.3D;
    @ConfigDoc(value = "Most the bottle turns toward a creature in one tick, in degrees.", impact = "Higher values hook around corners harder.")
    double turnDegreesPerTick = 10D;
    @ConfigDoc(value = "How long a creature you hurt stays prey, in ticks.", impact = "Higher values keep wounded creatures targetable longer.")
    long woundTicks = 200L;
    @ConfigDoc(value = "Longest a bottle is steered, in ticks.", impact = "Higher values steer slow, high lobs to the end.")
    int maxFlightTicks = 100;
    @ConfigDoc(value = "Ticks between reads of the Blood Trail while a bottle flies.", impact = "Higher values cost less and react slower.")
    long refreshTicks = 4L;
  }
}
