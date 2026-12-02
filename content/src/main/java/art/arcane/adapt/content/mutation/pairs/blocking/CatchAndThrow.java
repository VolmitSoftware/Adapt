package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Unarmed, first ability: a melee parry grabs the attacker with your free hand, as Grapple does.
 * Punch, release sneak or wait out the hold to throw it along your look; a thrown mob that hits a wall takes your
 * counter stacks as damage, those a counter on the grabbing parry spent included. Blocked hits build the stacks, as
 * Counter Guard's do.
 */
public final class CatchAndThrow extends ShieldAbility<CatchAndThrow.Config> {
  private static final Vec3 FREE_HAND = new Vec3(-0.45D, -0.2D, 0.9D);
  private final Map<UUID, Grab> grabs = new ConcurrentHashMap<>();
  private final Map<UUID, Hold> holds = new ConcurrentHashMap<>();

  public CatchAndThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"), Hook.PARRY, Hook.BLOCK);
  }

  @Override
  public void unregister() {
    for (Grab grab : grabs.values()) {
      grab.task().cancel();
    }
    grabs.clear();
    holds.values().forEach(Hold::drop);
    holds.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().stacksSpentByLevel, level), 0), 2);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    Guard.gain(defender, hit, 1, Guard.MAX_STACKS);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(attacker instanceof PlayerRef) && !(hit.damager() instanceof ProjectileRef)
        && !attacker.has(EntityTrait.BOSS) && !grabs.containsKey(defender.uuid()) && !holds.containsKey(defender.uuid())) {
      fire(defender, attacker, null, false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mob = use.target();
    PlayerRef p = use.player();
    EntityDamageByEntityEvent parried = context(EntityDamageByEntityEvent.class);
    if (mob == null || parried == null || !mob.isValid() || mob.isDead() || !canDamageTarget(p, mob)) {
      return Outcome.MISSED;
    }
    int holdTicks = byLevel(getConfig().holdTicksByLevel, use.level());
    int stacks = byLevel(getConfig().stacksSpentByLevel, use.level());
    if (HoldPort.current().available()) {
      return hold(p, mob, holdTicks, stacks, byLevel(getConfig().maxMassByLevel, use.level()), parried);
    }
    int[] held = new int[1];
    TaskHandle task = AdaptApi.scheduler().repeatEntity(mob, () -> {
      if (!p.isOnline() || !mob.isValid() || mob.isDead() || ++held[0] > holdTicks) {
        release(p);
        return;
      }
      Loc eye = p.eyeLocation();
      Vec3 look = eye.direction();
      Vec3 spot = eye.position().add(look.multiply(getConfig().holdDistance)).add(new Vec3(0, -mob.height() * 0.5D, 0));
      mob.setVelocity(spot.subtract(mob.location().position()).multiply(0.5D));
    }, 1L, 1L, () -> grabs.remove(p.uuid()));
    grabs.put(p.uuid(), new Grab(mob, task, stacks, parried));
    return Outcome.lasting(mob, holdTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void punch(PlayerInteractEvent e) {
    if (e.action().isLeftClick() && (grabs.containsKey(e.player().uuid()) || holds.containsKey(e.player().uuid()))) {
      release(e.player());
    }
  }

  /** A melee punch that lands on the held mob throws it rather than hitting it. */
  @Handle(priority = EventPriority.LOW)
  public void punchHeld(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing() || !(e.damager() instanceof PlayerRef p)) {
      return;
    }
    Hold hold = holds.get(p.uuid());
    Grab grab = grabs.get(p.uuid());
    boolean held = hold != null && hold.target().map((EntityRef target) -> target.uuid().equals(e.entity().uuid())).orElse(false)
        || grab != null && grab.mob().uuid().equals(e.entity().uuid());
    if (held) {
      e.setCancelled(true);
      release(p);
    }
  }

  @Handle
  public void unsneak(PlayerToggleSneakEvent e) {
    if (!e.isSneaking() && (grabs.containsKey(e.player().uuid()) || holds.containsKey(e.player().uuid()))) {
      release(e.player());
    }
  }

  /**
   * The real hold: the parried mob rides a hold anchor at the free hand and struggles there; a punch or a released
   * sneak lets go along the look, and the first real collision of the thrown mob spends the counter stacks on it.
   */
  private Outcome hold(PlayerRef p, LivingRef mob, int holdTicks, int stacks, double maxMass,
                       EntityDamageByEntityEvent parried) {
    HoldSpec spec = HoldSpec.builder(maxMass).handOffset(FREE_HAND).maxTicks(holdTicks)
        .breakFree(HoldSpec.BreakFree.BY_MASS)
        .onEnd((HoldEnd end) -> holds.remove(p.uuid(), end.hold()))
        .onImpact((HoldImpact impact) -> slam(p, impact, stacks, parried)).build();
    Optional<Hold> hold = HoldPort.current().begin(p, mob, spec);
    if (hold.isEmpty()) {
      return Outcome.MISSED;
    }
    holds.put(p.uuid(), hold.get());
    return Outcome.lasting(mob, holdTicks);
  }

  private void slam(PlayerRef p, HoldImpact impact, int stacks, EntityDamageByEntityEvent parried) {
    if (!(impact.thrown() instanceof LivingRef mob) || !mob.isValid() || mob.isDead()) {
      return;
    }
    GuardFx.shock(impact.at(), Math.min(3.0D, 1.0D + impact.speed()), Math.min(1.0D, impact.speed()), p);
    AdaptApi.scheduler().runEntity(mob, () -> {
      int countered = Guard.countered(p, parried);
      int struck = countered > 0 ? Math.min(stacks, countered) : Guard.spend(p, stacks);
      if (struck > 0 && canDamageTarget(p, mob)) {
        mob.setNoDamageTicks(0);
        Guard.strike(this, p, mob, struck);
      }
    });
  }

  private void release(PlayerRef p) {
    Hold hold = holds.remove(p.uuid());
    if (hold != null) {
      Vec3 throwing = p.eyeLocation().direction().multiply(getConfig().throwSpeed).add(0, getConfig().throwLift, 0);
      hold.release(throwing);
      return;
    }
    Grab grab = grabs.remove(p.uuid());
    if (grab == null) {
      return;
    }
    grab.task().cancel();
    LivingRef mob = grab.mob();
    if (!mob.isValid() || mob.isDead()) {
      return;
    }
    Vec3 throwing = p.eyeLocation().direction().multiply(getConfig().throwSpeed).add(0, getConfig().throwLift, 0);
    AdaptApi.scheduler().runEntity(mob, () -> {
      mob.setVelocity(throwing);
      Vec3 along = throwing.withY(0);
      watchFlight(p, mob, along, along.length(), grab, 0);
    });
    fx(mob.location().add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1F, 0.8F);
  }

  /**
   * Watches the thrown mob for a wall: its speed along the ground falls by more than half in one tick, below the stop
   * share of the throw, with a solid block ahead. Drag and ground friction alone never count.
   */
  private void watchFlight(PlayerRef p, LivingRef mob, Vec3 along, double last, Grab grab, int tick) {
    if (tick >= getConfig().flightTicks || !mob.isValid() || mob.isDead()) {
      return;
    }
    AdaptApi.scheduler().runEntity(mob, () -> {
      double now = mob.velocity().withY(0).length();
      if (now < along.length() * getConfig().wallStop && now < last * 0.5D && wallAhead(mob, along)) {
        // A counter on the grabbing parry already spent the stacks held then; the wall hit counts them again.
        int countered = Guard.countered(p, grab.parried());
        int struck = countered > 0 ? Math.min(grab.stacks(), countered) : Guard.spend(p, grab.stacks());
        if (struck > 0 && canDamageTarget(p, mob)) {
          mob.setNoDamageTicks(0);
          Guard.strike(this, p, mob, struck);
        }
        return;
      }
      watchFlight(p, mob, along, now, grab, tick + 1);
    }, 1L);
  }

  private static boolean wallAhead(LivingRef mob, Vec3 along) {
    if (along.lengthSquared() < 1.0E-6D) {
      return false;
    }
    Vec3 step = along.normalize().multiply((mob.width() / 2D) + 0.6D);
    Loc at = mob.location();
    for (int height = 0; height <= 1; height++) {
      if (at.world().blockAt(at.add(step.x(), height + 0.1D, step.z())).isSolid()) {
        return true;
      }
    }
    return false;
  }

  /** A held mob, the most stacks its wall hit spends, and the parry that grabbed it. */
  private record Grab(LivingRef mob, TaskHandle task, int stacks, EntityDamageByEntityEvent parried) {
  }

  @ConfigDescription("A melee parry grabs the attacker; a throw that hits a wall spends your counter stacks on it. Blocked hits build the stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks you can hold the grabbed attacker at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] holdTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Most counter stacks a wall hit spends at levels 1, 2 and 3.", impact = "Higher values hit the wall harder.")
    int[] stacksSpentByLevel = {2, 3, 4};
    @ConfigDoc(value = "Blocks in front of your eyes the attacker is held.", impact = "Higher values hold it farther off.")
    double holdDistance = 1.8D;
    @ConfigDoc(value = "Speed of the throw.", impact = "Higher values throw farther.")
    double throwSpeed = 1.6D;
    @ConfigDoc(value = "Upward speed added to the throw.", impact = "Higher values throw higher.")
    double throwLift = 0.3D;
    @ConfigDoc(value = "Ticks a thrown mob is watched for a wall hit.", impact = "Higher values catch later impacts.")
    int flightTicks = 20;
    @ConfigDoc(value = "Share of its throw speed below which a thrown mob counts as stopped by a wall.", impact = "Higher values count softer stops.")
    double wallStop = 0.3D;
    @ConfigDoc(value = "Heaviest creature a real hold can lift at levels 1, 2 and 3, where real holds exist.", impact = "Higher values catch bigger attackers.")
    double[] maxMassByLevel = {40D, 80D, 160D};
  }
}
