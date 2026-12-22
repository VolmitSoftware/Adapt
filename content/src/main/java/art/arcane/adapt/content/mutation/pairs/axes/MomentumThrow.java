package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Kinetics, first ability: a Worldsplitter throw made on the move carries the thrower's speed. The axe
 * flies faster, its flight hit gains damage for every block per tick of speed, and its landing smash throws harder.
 */
public final class MomentumThrow extends PairAbility<MomentumThrow.Config> {
  private static final Id KEY = Id.adapt("axes/pair/momentum_throw");
  private final RecentStep steps = new RecentStep(new ConcurrentHashMap<>());
  private final Map<UUID, Charged> charged = new ConcurrentHashMap<>();
  private final Map<UUID, Charged> landing = new ConcurrentHashMap<>();
  private final List<Subscription> subscriptions;

  public MomentumThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("breeze_rod"));
    requires(Worldsplitter.ID);
    Worldsplitter.shapeSmash(KEY, this::shape);
    AxeThrow.onModdedThrow(KEY, (PlayerRef player, AxeThrow.ThrowShape shape) -> {
      double flight = flight(player, bonus(player));
      return flight <= 1D ? shape : new AxeThrow.ThrowShape(shape.speedScale() * flight, shape.gravity(), shape.whirl());
    });
    subscriptions = List.of(
        Worldsplitter.onThrown(KEY, (PlayerRef player, UUID axe, Vec3 direction, int sourceSlot) -> thrown(player, axe)),
        Worldsplitter.onHit(this::hit),
        Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
          @Override
          public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
            burst(owner, impact);
          }
        }));
  }

  @Override
  public void unregister() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    charged.clear();
    landing.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedFactorByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().forceByLevel, level), 1) + "x", 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.player().vehicle() == null) {
      steps.record(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    charged.remove(e.player().uuid());
    landing.remove(e.player().uuid());
  }

  /** The player's horizontal speed in blocks per tick from their own steps; zero while riding. */
  double speed(PlayerRef player) {
    return player.vehicle() != null ? 0D : steps.step(player).length();
  }

  /** The damage share this throw gains, zero below the speed threshold or without the ability. */
  double bonus(PlayerRef player) {
    int level = getActiveLevel(player);
    double speed = speed(player);
    if (level <= 0 || speed < getConfig().minimumSpeed) {
      return 0D;
    }
    return Math.min(byLevel(getConfig().capByLevel, level), speed * byLevel(getConfig().speedFactorByLevel, level));
  }

  private double flight(PlayerRef player, double bonus) {
    int level = getActiveLevel(player);
    if (bonus <= 0D || level <= 0) {
      return 1D;
    }
    return 1D + getConfig().maxFlightBoost * Math.min(1D, bonus / byLevel(getConfig().capByLevel, level));
  }

  private void thrown(PlayerRef player, UUID axe) {
    if (isRuntimeRegistered() && bonus(player) > 0D) {
      fire(player, null, player.location(), false, new Launch(axe));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Launch launch = context(Launch.class);
    PlayerRef player = use.player();
    double bonus = bonus(player);
    if (launch == null || bonus <= 0D) {
      return Outcome.MISSED;
    }
    AxesKit.Launched thrown = AxesKit.justThrown(player);
    Id axeType = thrown == null ? Id.minecraft("iron_axe") : thrown.axeType();
    double flight = flight(player, bonus);
    ProjectileRef ball = thrown == null ? null : thrown.ball();
    if (ball != null && ball.uuid().equals(launch.axe())) {
      ball.setVelocity(ball.velocity().multiply(flight));
    }
    charged.put(player.uuid(), new Charged(launch.axe(), axeType, bonus, byLevel(getConfig().forceByLevel, use.level())));
    addStat(player, "axes.momentum-throw.throws", 1);
    if (thrown != null) {
      AxesKit.cue(this, thrown.entity(), AxesDeclarations.CUE_MOMENTUM_STREAK,
          FxArgs.builder().number("share", bonus / byLevel(getConfig().capByLevel, use.level())).build(),
          FxPriority.COMBAT, player, () -> fx(thrown.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .particle(Particles.dust(SkillMaterial.KINETICS_AIR, 0.6F), 3, 0D, 0D, 0D, 0.1D, 0D));
    }
    return Outcome.QUIET;
  }

  /** The flight hit: the throw's own damage times the stored share, added once per creature struck on the way out. */
  private void hit(PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) {
    Charged shot = charged.get(owner.uuid());
    if (phase != Worldsplitter.Phase.OUTBOUND || killed || shot == null || !target.isValid() || target.isDead()
        || !canDamageTarget(owner, target) || isProtectedFriendly(owner, target)) {
      return;
    }
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    int level = splitter == null ? 0 : AxesKit.level(owner, splitter);
    if (level <= 0) {
      return;
    }
    double thrownDamage = AxeThrow.meleeBaseDamage(shot.axeType()) * splitter.getDamageMultiplier(level);
    AbilityDamage.deal(target, thrownDamage * shot.bonus(), owner);
    addStat(owner, "axes.momentum-throw.damage", thrownDamage * shot.bonus());
  }

  /** The landing smash of a charged throw throws its creatures harder, as Windburst does. */
  private Worldsplitter.Smash shape(PlayerRef thrower, UUID axe, Worldsplitter.Smash smash) {
    Charged shot = charged.get(thrower.uuid());
    if (shot == null || !shot.axe().equals(axe) || getActiveLevel(thrower) <= 0) {
      return smash;
    }
    charged.remove(thrower.uuid(), shot);
    landing.put(thrower.uuid(), shot);
    return new Worldsplitter.Smash(smash.damage(), smash.force() * shot.force(), smash.radius());
  }

  private void burst(PlayerRef owner, Loc impact) {
    Charged shot = landing.remove(owner.uuid());
    if (shot == null || impact.world() == null) {
      return;
    }
    cue(impact, new FxCue(AxesDeclarations.CUE_MOMENTUM_BURST, FxArgs.builder().number("force", shot.force()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter plain) -> plain
            .particle(Particles.GUST, 2, 0D, 0.3D, 0D, 0.6D, 0D)
            .ring(Particles.dust(SkillMaterial.KINETICS_IMPACT, 0.7F), 1.2D, 10, 0.1D)
            .sound(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.8F, 1.0F));
  }

  private record Launch(UUID axe) {
  }

  /** A throw that left the hand at speed: its axe, the axe type, the damage share and the smash force scale. */
  private record Charged(UUID axe, Id axeType, double bonus, double force) {
  }

  @ConfigDescription("A Worldsplitter throw made on the move gains damage from your speed, flies faster and lands harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slowest horizontal speed, in blocks per tick, a throw needs to carry momentum.", impact = "Lower values let slower throws count.")
    double minimumSpeed = 0.12D;
    @ConfigDoc(value = "Damage share gained per block per tick of speed at levels 1, 2 and 3.", impact = "Higher values make fast throws hit harder.")
    double[] speedFactorByLevel = {1.5D, 2.0D, 2.5D};
    @ConfigDoc(value = "Most damage share a throw can gain at levels 1, 2 and 3.", impact = "Higher values raise the ceiling for very fast throws.")
    double[] capByLevel = {1.0D, 1.25D, 1.5D};
    @ConfigDoc(value = "Flight speed share added at the damage cap; less below it.", impact = "Higher values make charged axes fly faster.")
    double maxFlightBoost = 0.5D;
    @ConfigDoc(value = "Landing smash knockback multiplier at levels 1, 2 and 3.", impact = "Higher values scatter creatures farther.")
    double[] forceByLevel = {1.5D, 2.0D, 2.5D};
  }
}
