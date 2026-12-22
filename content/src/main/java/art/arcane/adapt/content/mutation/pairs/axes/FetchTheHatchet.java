package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Axes leading Taming, first ability: your nearest idle wolf runs to a thrown axe and brings it back, and a creature
 * the axe hit is marked for your pets as Alpha's Command marks one, with no bone spent.
 */
public final class FetchTheHatchet extends PairAbility<FetchTheHatchet.Config> {
  private static final Id WOLF = Id.minecraft("wolf");
  private static final Id GLOWING = Id.minecraft("glowing");
  private static final Rgb PET_MARK = new Rgb(214, 120, 60);

  public FetchTheHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wolf_spawn_egg"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/fetch_the_hatchet"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().wolfRangeByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().markMillisByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().bitePerStack, level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void strengthen(EntityDamageByEntityEvent hit) {
    PlayerRef owner = Pets.biteOwner(hit);
    if (owner == null || !(hit.entity() instanceof LivingRef target) || !eligible(owner, target)) {
      return;
    }
    SunderingCleave cleave = AxesKit.sunderingCleave(owner);
    if (cleave != null) {
      int stacks = Math.min(cleave.stacks(owner, target), cleave.getMaxStacks(cleave.getActiveLevel(owner)));
      hit.setDamage(hit.damage() * (1D + stacks * byLevel(getConfig().bitePerStack, getActiveLevel(owner))));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void shred(EntityDamageByEntityEvent hit) {
    PlayerRef owner = Pets.biteOwner(hit);
    if (owner != null && hit.finalDamage() > 0D && hit.entity() instanceof LivingRef target && eligible(owner, target)) {
      AxesKit.addSunder(owner, target, 1);
    }
  }

  private boolean eligible(PlayerRef owner, LivingRef target) {
    return getActiveLevel(owner) > 0 && getActiveDamageLevel(owner, target) > 0
        && (target instanceof PlayerRef || !TargetRules.claimed(target)) && TargetRules.harmable(this, owner, target)
        && !Mutations.farmed(owner, target);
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
    if (getActiveLevel(player) <= 0 || !player.world().uid().equals(impact.at().world().uid())) {
      return;
    }
    LivingRef struck = impact.hitEntity() instanceof LivingRef living && canDamageTarget(player, living) ? living : null;
    fire(player, struck, impact.at(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact ball = context(AxesKit.Impact.class);
    Loc impact = use.at();
    PlayerRef player = use.player();
    if (ball == null || impact == null) {
      return Outcome.MISSED;
    }
    double range = byLevel(getConfig().wolfRangeByLevel, use.level());
    MobRef wolf = idleWolf(player, range);
    LivingRef target = use.target();
    boolean marked = target != null && mark(player, target, range, use.level(), wolf);
    if (wolf == null) {
      return marked ? Outcome.INSTANT : Outcome.MISSED;
    }
    ItemRef carried = ball.modded() ? AxesKit.carriedAxe(player, ball.axe()) : null;
    Id held = AxesKit.hold(player, ball.axe());
    if (held == null) {
      return marked ? Outcome.INSTANT : Outcome.MISSED;
    }
    wolf.pathTo(impact, getConfig().runSpeed);
    double trip = wolf.location().distance(impact) + impact.distance(player.location());
    long ticks = Math.max(1L, Math.min(getConfig().maxFetchTicks, Math.round(trip / getConfig().blocksPerTick)));
    long pickup = Math.max(1L, ticks / 2L);
    if (carried != null && ball.flying() != null && ball.flying().active()) {
      ball.flying().remove();
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      AxesKit.drop(wolf);
      if (AxesKit.deliver(player, held)) {
        cue(player.location().add(0D, 1D, 0D), new FxCue(AxesDeclarations.CUE_FETCH_DELIVER, FxArgs.builder()
            .vector("from", wolf.location().add(0D, 0.5D, 0D).position()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback.burst(Particles.HEART, 3, 0.3D));
      }
    }, ticks, () -> AxesKit.deliver(player, held));
    AdaptApi.scheduler().runEntity(wolf, () -> {
      wolf.pathTo(player.location(), getConfig().runSpeed);
      if (carried != null) {
        AxesKit.carry(wolf, carried, (int) (ticks - pickup + 2L));
      }
    }, pickup);
    return Outcome.INSTANT;
  }

  private boolean mark(PlayerRef player, LivingRef target, double range, int level, MobRef fetcher) {
    boolean marked = false;
    int ticks = (int) (byLevel(getConfig().markMillisByLevel, level) / 50L);
    for (LivingRef pet : Pets.near(player, player.location(), range)) {
      if (pet instanceof MobRef mob && (fetcher == null || !mob.uuid().equals(fetcher.uuid()))) {
        mob.setTarget(target);
        AdaptApi.scheduler().runEntity(mob, () -> {
          if (mob.target() != null && mob.target().uuid().equals(target.uuid()) && target.isDead()) {
            mob.setTarget(null);
          }
        }, ticks);
        marked = true;
      }
    }
    if (marked && AxesKit.mark(this, player, target, PET_MARK, true, ticks)) {
      return true;
    }
    if (marked) {
      target.addEffect(EffectInstance.of(GLOWING, ticks, 0).withParticles(false));
    }
    return marked;
  }

  private static MobRef idleWolf(PlayerRef player, double range) {
    for (LivingRef pet : Pets.near(player, player.location(), range)) {
      if (pet instanceof MobRef mob && WOLF.equals(mob.type()) && mob.target() == null) {
        return mob;
      }
    }
    return null;
  }

  @ConfigDescription("Your nearest idle wolf fetches a thrown axe, and the creature it hit is marked for your pets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you a wolf and your pets are found in, at levels 1, 2 and 3.", impact = "Higher values reach pets farther off.")
    double[] wolfRangeByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "How long the struck creature stays marked at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep your pets on it longer.")
    long[] markMillisByLevel = {4_000L, 6_000L, 8_000L};
    @ConfigDoc(value = "Wolf running speed as a path speed.", impact = "Higher values fetch faster.")
    double runSpeed = 1.4D;
    @ConfigDoc(value = "Blocks a wolf covers per tick, used to time the fetch.", impact = "Higher values hand the axe back sooner.")
    double blocksPerTick = 0.35D;
    @ConfigDoc(value = "Longest a fetch may take, in ticks.", impact = "Lower values cap the wait for far throws.")
    long maxFetchTicks = 100L;
    @ConfigDoc(value = "Bonus bite damage per Sunder stack at each level.", impact = "Higher values make the pack stronger as it strips armor.")
    double[] bitePerStack = {0.1D, 0.15D, 0.2D};
  }
}
