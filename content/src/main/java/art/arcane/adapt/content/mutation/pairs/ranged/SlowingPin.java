package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Chronos, third ability: Pinning Shot hits add Aberrant Touch stacks, so a creature you keep pinning is
 * rooted in place.
 */
public final class SlowingPin extends PairAbility<SlowingPin.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int TARGET_LIMIT = 256;
  private final Map<UUID, Stack> stacks = new ConcurrentHashMap<>();

  public SlowingPin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
    requires(RangedPinningShot.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksPerHitByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && ArrowShots.pinned(target)) {
        fire(player, target, target.location(), false);
      }
    }, 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    if (stacks.size() > TARGET_LIMIT) {
      stacks.values().removeIf((Stack stack) -> now - stack.tick() > getConfig().stackResetTicks);
    }
    Stack before = stacks.get(target.uuid());
    int count = (before == null || now - before.tick() > getConfig().stackResetTicks ? 0 : before.count())
        + byLevel(getConfig().stacksPerHitByLevel, use.level());
    if (count >= getConfig().rootAtStacks) {
      ChronosRoot.root(target, byLevel(getConfig().rootTicksByLevel, use.level()), getConfig().rootAmplifier);
      ChronosAberrantTouch.rootFx(this, target, ChronosBind.SLOWING_PIN, use.player());
      stacks.remove(target.uuid());
      return Outcome.INSTANT;
    }
    stacks.put(target.uuid(), new Stack(count, now));
    TimePort time = TimePort.current();
    if (time.entitiesAvailable()
        && time.scale(target, Math.max(getConfig().leastTimeScale, time.factor(target) * 0.75D), getConfig().slownessTicks)) {
      return Outcome.INSTANT;
    }
    EffectInstance slow = target.effect(SLOWNESS);
    int amplifier = Math.min(getConfig().maxSlownessAmplifier, slow == null ? 0 : slow.amplifier() + 1);
    int ticks = Math.max(slow == null ? 0 : slow.durationTicks(), getConfig().slownessTicks);
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, amplifier).withAmbient(true));
    return Outcome.INSTANT;
  }

  private record Stack(int count, long tick) {
  }

  @ConfigDescription("Pinning Shot hits add Aberrant Touch stacks, and enough of them root the creature.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Aberrant Touch stacks each pinning hit adds at levels 1, 2 and 3.", impact = "Higher values root sooner.")
    int[] stacksPerHitByLevel = {1, 1, 2};
    @ConfigDoc(value = "Ticks a rooted creature stays in place at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] rootTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Stacks that root the creature, as Aberrant Touch roots at five.", impact = "Lower values root sooner.")
    int rootAtStacks = 5;
    @ConfigDoc(value = "Slowness amplifier of the root.", impact = "Higher values hold the creature more firmly.")
    int rootAmplifier = 10;
    @ConfigDoc(value = "Ticks without a pinning hit after which the stacks start over.", impact = "Higher values give more time between hits.")
    int stackResetTicks = 100;
    @ConfigDoc(value = "Highest slowness amplifier the stacks build to before the root.", impact = "Higher values slow harder before the root.")
    int maxSlownessAmplifier = 3;
    @ConfigDoc(value = "Ticks of slowness each stack gives at least.", impact = "Higher values keep the slow on longer.")
    int slownessTicks = 60;
    @ConfigDoc(value = "Lowest share of normal speed the stacks slow a creature's time to, where the server scales ticks.", impact = "Lower values slow pinned creatures further.")
    double leastTimeScale = 0.25D;
  }
}
