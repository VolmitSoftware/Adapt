package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsShockwave;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Ranged, third ability: your arrow hitting a creature your smash, Windburst, Comet wave or Dead Zone
 * shove threw into the air hits harder and lifts it a block, keeping it up for the next arrow, for a few seconds at most.
 */
public final class SkyJuggle extends PairAbility<SkyJuggle.Config> {
  static final Id CUE = Id.adapt("kinetics/sky_juggle");
  private static final int MAX_TRACKED = 256;
  private final Map<UUID, Juggle> juggles = new ConcurrentHashMap<>();

  public SkyJuggle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("breeze_rod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().lift, 0), 2);
    statLore(v, Format.duration(getConfig().maxJuggleTicks * 50L, 0), 3);
  }

  @Override
  public void unregister() {
    juggles.clear();
    super.unregister();
  }

  /** The creature a smash lands on is thrown by it, as the creatures its waves push are. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      start(e.target().uuid(), p.uuid(), AdaptApi.clock().tick());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef arrow) || !RangedProjectiles.isArrowLike(arrow)
        || !(arrow.shooter() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || target.isOnGround() || getActiveLevel(p) <= 0) {
      return;
    }
    Juggle juggle = juggle(target.uuid(), p.uuid());
    if (juggle != null && TargetRules.harmable(this, p, target)) {
      fire(p, target, target.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    e.setDamage(e.damage() * (1D + byLevel(c.bonusByLevel, use.level())));
    long now = AdaptApi.clock().tick();
    juggles.computeIfPresent(target.uuid(), (UUID id, Juggle old) -> new Juggle(old.thrower(), old.thrown(), now));
    if (!(target instanceof PlayerRef)) {
      Vec3 velocity = target.velocity();
      double rise = Math.sqrt(2D * KineticsKit.GRAVITY * Math.max(0D, c.lift));
      target.setVelocity(new Vec3(velocity.x(), Math.max(velocity.y(), rise), velocity.z()));
    }
    addStat(use.player(), "kinetics.sky-juggle.hits", 1);
    cue(target.location(), new FxCue(CUE, KineticsKit.args(this).number("width", target.width()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 4, 0D, -0.1D, 0D, Math.max(0.2D, target.width() * 0.5D), 0.02D));
    return Outcome.QUIET;
  }

  /**
   * The live juggle on the creature for this shooter: started by its own throw in the last {@code markTicks}, or kept
   * up by a juggle hit since, and never past {@code maxJuggleTicks} after the first throw.
   */
  private @Nullable Juggle juggle(UUID target, UUID shooter) {
    long now = AdaptApi.clock().tick();
    Config c = getConfig();
    KineticsShockwave.Thrown thrown = KineticsShockwave.thrown(target);
    Juggle juggle = juggles.get(target);
    if (thrown != null && thrown.thrower().equals(shooter) && now - thrown.tick() <= c.markTicks
        && (juggle == null || !juggle.thrower().equals(shooter) || thrown.tick() > juggle.thrown() + c.maxJuggleTicks)) {
      juggle = start(target, shooter, thrown.tick());
    }
    if (juggle == null || !juggle.thrower().equals(shooter) || now - juggle.thrown() > c.maxJuggleTicks
        || now - juggle.lifted() > c.markTicks) {
      return null;
    }
    return juggle;
  }

  private Juggle start(UUID target, UUID thrower, long tick) {
    if (juggles.size() >= MAX_TRACKED) {
      long now = AdaptApi.clock().tick();
      juggles.values().removeIf((Juggle old) -> now - old.thrown() > getConfig().maxJuggleTicks);
    }
    Juggle juggle = new Juggle(thrower, tick, tick);
    juggles.put(target, juggle);
    return juggle;
  }

  /** Who threw the creature, the tick of the throw and the tick it was last thrown or lifted. */
  private record Juggle(UUID thrower, long thrown, long lifted) {
  }

  @ConfigDescription("Your arrows hit harder on creatures your smash threw into the air, and keep them up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra arrow damage on a thrown creature at levels 1, 2 and 3, as a share.", impact = "Higher values make juggle shots hit harder.")
    double[] bonusByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "How high a juggle hit lifts a creature, in blocks. Players are never lifted.", impact = "Higher values keep creatures up longer.")
    double lift = 1D;
    @ConfigDoc(value = "Ticks after the throw, or after the last juggle hit, an arrow still counts.", impact = "Higher values leave longer between shots.")
    int markTicks = 40;
    @ConfigDoc(value = "Longest a creature can be juggled after the throw, in ticks.", impact = "Higher values allow longer juggles.")
    int maxJuggleTicks = 80;
  }
}
