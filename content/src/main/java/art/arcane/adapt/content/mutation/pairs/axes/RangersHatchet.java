package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.ranged.RangedForce;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Axes leading Ranged, first ability: a thrown axe flies at Force Shot speed and Arrow Recovery puts it back in your
 * hand when it hits. From level 2 it pierces one more creature, and at level 3 a block hit bounces once into a creature.
 */
public final class RangersHatchet extends PairAbility<RangersHatchet.Config> {
  private static final int RETURN_TICKS = 8;
  private static final Id TRIDENT_RETURN = Id.minecraft("item.trident.return");
  private static final Id ARROW_HIT = Id.minecraft("entity.arrow.hit");
  private final Map<UUID, Integer> flights = new ConcurrentHashMap<>();

  public RangersHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/rangers_hatchet"), this::impact);
    AxeThrow.onModdedThrow(Id.adapt("axes/pair/rangers_hatchet"), (PlayerRef thrower, AxeThrow.ThrowShape shape) ->
        getActiveLevel(thrower) > 0 ? new AxeThrow.ThrowShape(shape.speedScale() * (1D + speedBonus(thrower)),
            shape.gravity() * getConfig().moddedGravityShare, shape.whirl()) : shape);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(speedBonus(null), 0), 1);
    statLore(v, onOff(level >= getConfig().pierceLevel), 2);
    statLore(v, onOff(level >= getConfig().bounceLevel), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    thrown(e.player());
  }

  private void thrown(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    AxesKit.Launched launched = AxesKit.justThrown(player);
    ProjectileRef ball = launched == null ? null : launched.ball();
    if (ball != null && !flights.containsKey(ball.uuid()) && flights.size() < getConfig().maxTracked) {
      flights.put(ball.uuid(), getActiveLevel(player));
      UUID id = ball.uuid();
      AxesKit.whenGone(player, ball, () -> flights.remove(id));
      ball.setVelocity(ball.velocity().multiply(1D + speedBonus(player)));
    } else if (launched != null && ball == null) {
      Fx.attach(this, launched.entity(), new FxCue(AxesDeclarations.CUE_RANGER_STREAK, FxArgs.EMPTY), FxKind.AESTHETIC,
          player);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    flights.remove(impact.axe());
    PlayerRef player = impact.thrower();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, impact.hitEntity() instanceof LivingRef living ? living : null, impact.at(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact e = context(AxesKit.Impact.class);
    Loc impact = use.at();
    if (e == null || impact == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = AxeThrow.meleeBaseDamage(e.axeType()) * getConfig().extraHitShare;
    LivingRef struck = use.target();
    if (struck != null && use.level() >= getConfig().pierceLevel) {
      Vec3 heading = e.velocity().lengthSquared() > 1.0E-6D ? e.velocity().normalize()
          : struck.location().position().subtract(player.location().position()).normalize();
      strike(player, next(player, impact.add(heading.multiply(getConfig().pierceReach * 0.5D)), getConfig().pierceReach,
          struck), damage, impact);
    } else if (struck == null && e.hitBlock() != null && use.level() >= getConfig().bounceLevel) {
      strike(player, next(player, impact, getConfig().bounceReach, null), damage, impact);
    }
    if (!e.modded()) {
      flyHome(player, e, impact);
    }
    AxesKit.recall(player, e.axe());
    return Outcome.INSTANT;
  }

  private LivingRef next(PlayerRef player, Loc around, double reach, LivingRef skip) {
    return AxesKit.around(player, around, reach).stream()
        .filter((LivingRef candidate) -> (skip == null || !candidate.uuid().equals(skip.uuid()))
            && canDamageTarget(player, candidate))
        .min(Comparator.comparingDouble((LivingRef candidate) -> candidate.location().distanceSquared(around)))
        .orElse(null);
  }

  private void strike(PlayerRef player, LivingRef target, double damage, Loc impact) {
    if (target == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    Loc chest = target.location().add(0D, target.height() * FxAnchors.CONTACT_HEIGHT, 0D);
    Fx.cue(this, chest, new FxCue(AxesDeclarations.CUE_RANGER_STRIKE, FxArgs.builder().vector("from", impact.position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 4, 0D, 0D, 0D, 0.2D, 0.1D)
            .sound(ARROW_HIT, 0.6F, 1.1F));
  }

  /**
   * The snowball axe coming home: the real axe drawn arcing back to the hand where clients draw fly-ins, and as an
   * item display for everybody else.
   */
  private void flyHome(PlayerRef player, AxesKit.Impact e, Loc impact) {
    ItemRef axe = e.entity() instanceof ProjectileRef ball ? ball.item() : null;
    if (axe == null || axe.isEmpty()) {
      return;
    }
    boolean flown = FlyInPort.current().fly(axe, impact, player, new FlyInSpec(1, RETURN_TICKS, 0.5D, TRIDENT_RETURN));
    Predicate<PlayerRef> audience = GearRigs.audience(flown);
    AxesKit.returnArc(this, player, axe, impact, RETURN_TICKS, audience,
        () -> AxesKit.sound(this, player.location(), player, TRIDENT_RETURN, 0.5F, 1.3F, audience));
  }

  private double speedBonus(PlayerRef player) {
    RangedForce force = owned(RangedForce.ID, RangedForce.class);
    if (force == null || !force.isEnabled()) {
      return getConfig().speedBonus;
    }
    int level = player == null ? 1 : Math.max(1, AxesKit.level(player, force));
    return force.getSpeed(force.getLevelPercent(level));
  }

  @Override
  protected void onRuntimeActivated() {
  }

  @Override
  public void unregister() {
    flights.clear();
    super.unregister();
  }

  @ConfigDescription("Thrown axes fly at Force Shot speed and come back on a hit; they pierce from level 2 and bounce at 3.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed bonus used when Force Shot is not registered, as a share of the throw.", impact = "Higher values throw faster.")
    double speedBonus = 0.3D;
    @ConfigDoc(value = "Level from which the axe pierces one more creature.", impact = "Lower values unlock piercing sooner.")
    int pierceLevel = 2;
    @ConfigDoc(value = "Level from which a block hit bounces into a creature.", impact = "Lower values unlock the bounce sooner.")
    int bounceLevel = 3;
    @ConfigDoc(value = "Share of the axe's melee damage a pierce or bounce hit deals.", impact = "Higher values make the extra hit hurt more.")
    double extraHitShare = 0.5D;
    @ConfigDoc(value = "Blocks past the first creature a pierce reaches.", impact = "Higher values pierce farther.")
    double pierceReach = 6D;
    @ConfigDoc(value = "Blocks around a block hit the bounce seeks a creature in.", impact = "Higher values bounce farther.")
    double bounceReach = 5D;
    @ConfigDoc(value = "Most throws remembered at once.", impact = "Lower values bound memory on busy servers.")
    int maxTracked = 256;
    @ConfigDoc(value = "Share of normal gravity a modded thrown axe keeps, for a flatter arc.", impact = "Lower values fly flatter.")
    double moddedGravityShare = 0.4D;
  }
}
