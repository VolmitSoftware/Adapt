package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Agility, second ability: a trident thrown at full sprint or just after an Agility move flies faster
 * and flatter, hits harder with more knockback and, at the top level, passes through one creature. A kill with such a
 * throw gives back an Air Dash charge.
 */
public final class JavelinRun extends PairAbility<JavelinRun.Config> {
  private static final AgilityMoves.MoveKind[] MOVES = {AgilityMoves.MoveKind.DASH, AgilityMoves.MoveKind.WALL_JUMP,
      AgilityMoves.MoveKind.VAULT, AgilityMoves.MoveKind.SUPER_JUMP, AgilityMoves.MoveKind.SLIDE};
  private static final int HIT_TICKS = 8;

  private final Map<UUID, Throw> throwsInFlight = new ConcurrentHashMap<>();
  private final Map<UUID, Struck> struck = new ConcurrentHashMap<>();

  public JavelinRun(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void unregister() {
    throwsInFlight.clear();
    struck.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().speedMultiplier, 1), 2);
    statLore(v, byLevel(getConfig().piercesByLevel, level), 3);
    statLore(v, Format.duration(getConfig().windowMillis, 1), 4);
  }

  /** Whether the throw counts as moving: at full sprint, or within the window after an Agility move. */
  boolean moving(PlayerRef player) {
    if (AgilityMoves.movedWithin(player, getConfig().windowMillis, MOVES)) {
      return true;
    }
    if (!player.isSprinting()) {
      return false;
    }
    AgilityWindUp windUp = PairAbility.owned(AgilityWindUp.ID, AgilityWindUp.class);
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    return (windUp != null && windUp.atTopSpeed(player)) || (slipstream != null && slipstream.atFullSpeed(player));
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef trident = e.projectile();
    PlayerRef player = SeaborneKit.thrower(trident);
    throwsInFlight.remove(trident.uuid());
    if (player == null || getActiveLevel(player) <= 0 || !moving(player)) {
      return;
    }
    fire(player, trident, trident.location(), false, trident);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef trident = context(ProjectileRef.class);
    if (trident == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    long now = System.currentTimeMillis();
    throwsInFlight.values().removeIf((Throw old) -> now - old.at > getConfig().flightMillis);
    trident.setVelocity(trident.velocity().multiply(getConfig().speedMultiplier));
    trident.setGravityScale(getConfig().gravityScale);
    throwsInFlight.put(trident.uuid(), new Throw(player.uuid(), level, byLevel(getConfig().piercesByLevel, level), now));
    int ticks = (int) Math.max(1L, getConfig().flightMillis / 50L);
    cue(trident, new FxCue(SeaborneDeclarations.Cues.JAVELIN_RUN, FxArgs.builder()
            .integer("ticks", ticks).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.5F, 1.5F);
          timeline(trident, FxKind.AESTHETIC, player).duration(ticks).priority(FxPriority.TRAIL).cullRadius(48D)
              .frame((FxEmitter wake, int tick, double progress) -> wake
                  .particle(Particles.dust(SkillMaterial.AGILITY_AIR, 0.7F), 1, 0D, 0D, 0D, 0.02D, 0D))
              .start();
        });
    return Outcome.QUIET;
  }

  /** At the top level the first creature in the way is struck by the ability and the trident flies on. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    ProjectileRef trident = e.projectile();
    Throw thrown = throwsInFlight.get(trident.uuid());
    if (thrown == null) {
      return;
    }
    if (!(e.hitEntity() instanceof LivingRef target)) {
      throwsInFlight.remove(trident.uuid());
      return;
    }
    PlayerRef player = SeaborneKit.thrower(trident);
    if (thrown.pierces <= 0 || player == null || target.uuid().equals(player.uuid())
        || isProtectedFriendly(player, target) || !canDamageTarget(player, target)) {
      return;
    }
    thrown.pierces--;
    e.setCancelled(true);
    double damage = getConfig().tridentDamage * (1D + byLevel(getConfig().damageByLevel, thrown.level));
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    landed(player, target, trident.velocity());
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef trident) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Throw thrown = throwsInFlight.remove(trident.uuid());
    PlayerRef player = SeaborneKit.thrower(trident);
    if (thrown == null || player == null || !player.uuid().equals(thrown.owner) || !canDamageTarget(player, target)) {
      return;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().damageByLevel, thrown.level)));
    landed(player, target, trident.velocity());
  }

  /** A moving throw struck {@code target}: the extra knockback, the hit cue and the kill watch. */
  private void landed(PlayerRef player, LivingRef target, Vec3 flight) {
    long now = System.currentTimeMillis();
    struck.values().removeIf((Struck old) -> now - old.at > getConfig().killWindowMillis);
    struck.put(target.uuid(), new Struck(player, now));
    Vec3 push = flight.withY(0D);
    if (push.lengthSquared() > 1.0E-6D && !isProtectedFriendly(player, target)) {
      Vec3 knock = push.normalize().multiply(getConfig().knockback);
      AdaptApi.scheduler().runEntity(target, () -> target.setVelocity(target.velocity().add(knock).withY(
          Math.max(target.velocity().y(), getConfig().knockLift))), 1L);
    }
    Loc at = target.location().add(0D, target.height() * 0.6D, 0D);
    cue(at, new FxCue(SeaborneDeclarations.Cues.JAVELIN_RUN, FxArgs.builder()
            .integer("ticks", HIT_TICKS).flag("hit", true).vector("direction", push).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .burst(Particles.SPLASH, 10, 0.35D)
            .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 1F), 5, 0D, 0D, 0D, 0.3D, 0D)
            .sound(Sounds.ITEM_TRIDENT_HIT, 0.6F, 1.5F));
  }

  /** A creature a moving throw struck died: one Air Dash charge comes back, never from a farmed mob. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef dead = e.entity();
    Struck hit = struck.remove(dead.uuid());
    if (hit == null || System.currentTimeMillis() - hit.at > getConfig().killWindowMillis) {
      return;
    }
    PlayerRef player = hit.owner;
    if (!player.isOnline() || getActiveLevel(player) <= 0 || Mutations.farmed(player, dead)) {
      return;
    }
    AgilityMoves.refundAirCharges(player, 1);
  }

  private static final class Throw {
    private final UUID owner;
    private final int level;
    private final long at;
    private int pierces;

    private Throw(UUID owner, int level, int pierces, long at) {
      this.owner = owner;
      this.level = level;
      this.pierces = pierces;
      this.at = at;
    }
  }

  private record Struck(PlayerRef owner, long at) {
  }

  @ConfigDescription("A trident thrown at full sprint or just after an Agility move flies faster, hits harder and can pierce; a kill gives back an Air Dash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of a moving throw at levels 1, 2 and 3, as a share of its own damage.", impact = "Higher values hit harder.")
    double[] damageByLevel = {0.3D, 0.5D, 0.75D};
    @ConfigDoc(value = "Creatures a moving throw passes through before it stops, at levels 1, 2 and 3.", impact = "Higher values hit more of a line.")
    int[] piercesByLevel = {0, 0, 1};
    @ConfigDoc(value = "How much faster a moving throw leaves the hand.", impact = "Higher values throw faster and farther.")
    double speedMultiplier = 1.5D;
    @ConfigDoc(value = "Gravity on a moving throw, as a share of a trident's own.", impact = "Lower values fly flatter.")
    double gravityScale = 0.5D;
    @ConfigDoc(value = "How long after an Agility move a throw still counts as moving, in milliseconds.", impact = "Higher values give more time to throw.")
    long windowMillis = 1_500L;
    @ConfigDoc(value = "Damage of a thrown trident before the bonus, dealt to a creature the throw passes through.", impact = "Higher values hurt pierced creatures more.")
    double tridentDamage = 8D;
    @ConfigDoc(value = "Extra knockback of a moving throw, in blocks per tick.", impact = "Higher values push targets farther.")
    double knockback = 0.5D;
    @ConfigDoc(value = "Least upward push with the extra knockback, in blocks per tick.", impact = "Higher values lift targets as they are pushed.")
    double knockLift = 0.2D;
    @ConfigDoc(value = "How long a moving throw stays boosted in flight, in milliseconds.", impact = "Higher values keep long throws boosted.")
    long flightMillis = 4_000L;
    @ConfigDoc(value = "How long after a moving throw's hit a death counts as its kill, in milliseconds.", impact = "Higher values credit slower deaths.")
    long killWindowMillis = 1_000L;
  }
}
