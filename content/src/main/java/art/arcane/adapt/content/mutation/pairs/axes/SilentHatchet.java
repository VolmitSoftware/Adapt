package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Stealth, first ability: a thrown axe that hits a creature that cannot see you lands Assassinate damage,
 * and from level 2 a kill brings the axe straight back to your hand with its throw cooldown cleared.
 */
public final class SilentHatchet extends PairAbility<SilentHatchet.Config> {
  private final Map<UUID, Strike> strikes = new ConcurrentHashMap<>();

  public SilentHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/silent_hatchet"), this::impact);
    AxeThrow.onModdedThrow(Id.adapt("axes/pair/silent_hatchet"), (PlayerRef thrower, AxeThrow.ThrowShape shape) ->
        getActiveLevel(thrower) > 0 ? new AxeThrow.ThrowShape(shape.speedScale(), shape.gravity(), false) : shape);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().assassinateByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().returnLevel), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (!(impact.hitEntity() instanceof LivingRef target) || target instanceof PlayerRef
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target) || !unaware(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact ball = context(AxesKit.Impact.class);
    LivingRef target = use.target();
    if (ball == null || target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double bonus = AxeThrow.meleeBaseDamage(ball.axeType()) * (getConfig().assassinateMultiplier - 1D)
        * byLevel(getConfig().assassinateByLevel, use.level());
    if (use.level() >= getConfig().returnLevel) {
      strikes.put(target.uuid(), new Strike(player.uuid(), ball.axe(), ball.axeType(),
          System.currentTimeMillis() + getConfig().killWindowMillis));
    }
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, bonus, player));
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(AxesDeclarations.CUE_SILENT_STRIKE, FxArgs.builder()
        .vector("direction", AxeThrow.hitDirection(player, target)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.SMOKE, 8, 0.3D)
            .burst(Particles.CRIT, 10, 0.35D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Strike strike = strikes.remove(e.entity().uuid());
    if (strike == null || strike.until() < System.currentTimeMillis()) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(strike.thrower());
    if (player != null && player.isOnline()) {
      ItemRef axe = AxesKit.carriedAxe(player, strike.projectile());
      if (AxesKit.recall(player, strike.projectile()) && axe != null) {
        AxeFidelity.flyIn(axe, e.entity().location().add(0D, 0.5D, 0D), player);
      }
      AxeThrow.scaleCooldown(player, strike.axe(), 0D);
    }
  }

  /** A mob that is not after the player and either cannot see them or faces away, or one Stealth says has lost them. */
  static boolean unaware(PlayerRef player, LivingRef target) {
    StealthCore core = owned(StealthCore.ID, StealthCore.class);
    if (core != null && core.isEnabled() && core.unseenBy(player, target)) {
      return true;
    }
    if (target instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      return false;
    }
    if (player.isInvisible() || !target.hasLineOfSight(player)) {
      return true;
    }
    Vec3 facing = target.eyeLocation().direction();
    Vec3 toPlayer = player.location().position().subtract(target.location().position());
    return toPlayer.lengthSquared() > 1.0E-6D && facing.dot(toPlayer.normalize()) < 0D;
  }

  @Override
  public void unregister() {
    strikes.clear();
    super.unregister();
  }

  private record Strike(UUID thrower, UUID projectile, Id axe, long until) {
  }

  @ConfigDescription("A thrown axe on a creature that cannot see you lands Assassinate damage; a kill brings the axe back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Assassinate's strike the throw lands at levels 1, 2 and 3.", impact = "Higher values make unseen throws deadlier.")
    double[] assassinateByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Assassinate's damage multiplier on the axe's melee damage.", impact = "Higher values make unseen throws deadlier.")
    double assassinateMultiplier = 2.5D;
    @ConfigDoc(value = "Level from which a kill brings the axe straight back.", impact = "Lower values unlock the return sooner.")
    int returnLevel = 2;
    @ConfigDoc(value = "Milliseconds after the hit a death still counts as the throw's kill.", impact = "Raise it if kills by the throw are missed.")
    long killWindowMillis = 1_000L;
  }
}
