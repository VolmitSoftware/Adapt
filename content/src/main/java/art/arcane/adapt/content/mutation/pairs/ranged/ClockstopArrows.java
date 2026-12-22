package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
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
 * Ranged leading Chronos, third ability: every arrow hit slows the creature's clock, and the third hit within the
 * window stops it dead for a moment. A creature is stopped once per lock, a boss for half as long, and a player is
 * only ever slowed.
 */
public final class ClockstopArrows extends PairAbility<ClockstopArrows.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Stack> stacks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> stopped = new ConcurrentHashMap<>();

  public ClockstopArrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blue_ice"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Integer.toString(getConfig().stacksToStop), 1);
    statLore(v, Format.duration(byLevel(getConfig().stopTicksByLevel, level) * 50D, 1), 2);
    statLore(v, Format.duration(getConfig().stopLockTicks * 50D, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !target.isValid() || target.isDead()
        || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    prune(now);
    boolean player = target instanceof PlayerRef;
    boolean locked = now - stopped.getOrDefault(target.uuid(), Long.MIN_VALUE / 2) < getConfig().stopLockTicks;
    int cap = player ? getConfig().playerMaxStacks : locked ? getConfig().stacksToStop - 1 : getConfig().stacksToStop;
    Stack before = stacks.get(target.uuid());
    int count = Math.min(cap, (before == null || now - before.tick() > getConfig().stackWindowTicks ? 0 : before.count()) + 1);
    if (count >= getConfig().stacksToStop && !player) {
      stop(use.player(), target, byLevel(getConfig().stopTicksByLevel, use.level()), now);
      return Outcome.QUIET;
    }
    stacks.put(target.uuid(), new Stack(count, now));
    slow(target, count);
    cue(use.player(), target, count, false);
    return Outcome.QUIET;
  }

  private void stop(PlayerRef archer, LivingRef target, int ticks, long now) {
    int held = TargetRules.isBoss(target) ? Math.max(1, (int) Math.round(ticks * getConfig().bossStopShare)) : ticks;
    stacks.remove(target.uuid());
    stopped.put(target.uuid(), now);
    ChronosRoot.root(target, held, getConfig().rootAmplifier);
    AdaptApi.scheduler().runEntity(target, () -> ChronosTime.release(target), held + 1L);
    addStat(archer, "ranged.clockstop-arrows.stops", 1);
    cue(archer, target, getConfig().stacksToStop, true);
  }

  private void slow(LivingRef target, int count) {
    int amplifier = Math.max(0, count - 1);
    int ticks = getConfig().slowTicks;
    if (!(target instanceof PlayerRef) && ChronosTime.slow(target, ticks, amplifier)) {
      return;
    }
    EffectInstance slow = target.effect(SLOWNESS);
    int ticksLeft = slow == null ? 0 : slow.durationTicks();
    target.addEffect(EffectInstance.of(SLOWNESS, Math.max(ticks, ticksLeft), amplifier).withAmbient(true));
  }

  private void cue(PlayerRef archer, LivingRef target, int count, boolean stop) {
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(RangedPairCues.CLOCKSTOP_ARROWS,
            FxArgs.builder().integer("stacks", count).flag("stop", stop).number("height", target.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, archer, (FxEmitter emitter) -> emitter
            .particle(Particles.END_ROD, 3 + count * 2, 0.3D, 0.3D, 0.3D, 0.02D, 0D));
  }

  private void prune(long now) {
    if (stacks.size() > getConfig().trackedTargetLimit) {
      stacks.values().removeIf((Stack stack) -> now - stack.tick() > getConfig().stackWindowTicks);
    }
    if (stopped.size() > getConfig().trackedTargetLimit) {
      stopped.values().removeIf((Long tick) -> now - tick > getConfig().stopLockTicks);
    }
  }

  private record Stack(int count, long tick) {
  }

  @ConfigDescription("Arrow hits slow a creature's clock, and the third hit within the window stops it in place for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Hits on one creature that stop it.", impact = "Lower values stop creatures sooner.")
    int stacksToStop = 3;
    @ConfigDoc(value = "Ticks after a hit within which the next hit stacks.", impact = "Higher values give more time between hits.")
    int stackWindowTicks = 80;
    @ConfigDoc(value = "Ticks a stack of slowed time lasts.", impact = "Higher values keep the slow on longer.")
    int slowTicks = 80;
    @ConfigDoc(value = "Ticks a stopped creature stays stopped at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] stopTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Share of the stop a boss gets.", impact = "Higher values hold bosses longer.")
    double bossStopShare = 0.5D;
    @ConfigDoc(value = "Ticks after a stop before the same creature can be stopped again.", impact = "Lower values let the same creature be stopped more often.")
    int stopLockTicks = 160;
    @ConfigDoc(value = "Most stacks a player can be given; players are never stopped.", impact = "Higher values slow players harder.")
    int playerMaxStacks = 2;
    @ConfigDoc(value = "Slowness amplifier the stop gets where the server cannot scale a creature's ticks.", impact = "Higher values hold the creature more firmly there.")
    int rootAmplifier = 10;
    @ConfigDoc(value = "Creatures tracked before spent stacks are swept.", impact = "Higher values keep more history before cleanup.")
    int trackedTargetLimit = 256;
  }
}
