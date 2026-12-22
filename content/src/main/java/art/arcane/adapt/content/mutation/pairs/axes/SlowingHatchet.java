package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Chronos, second ability: a thrown axe lands slow stacks, and enough stacks root the target for a moment.
 * A target that was rooted cannot be rooted again for a while, players are only slowed hard once in a while, and bosses
 * are never rooted.
 */
public final class SlowingHatchet extends PairAbility<SlowingHatchet.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final long TICK_MILLIS = 50L;
  private static final Id MODDED_HIT = Id.adapt("axes/pair/slowing_hatchet");
  private final Map<UUID, Stacks> stacks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> rootImmuneUntil = new ConcurrentHashMap<>();

  public SlowingHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(MODDED_HIT, this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    forget(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    if (e.phase() == ChunkEntitiesEvent.Phase.UNLOAD) {
      for (EntityRef entity : e.entities()) {
        forget(entity.uuid());
      }
    }
  }

  private void forget(UUID id) {
    stacks.remove(id);
    rootImmuneUntil.remove(id);
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (impact.hitEntity() instanceof LivingRef target && getActiveLevel(player) > 0
        && (target instanceof PlayerRef ? TargetRules.harmable(this, player, target) : canDamageTarget(player, target))) {
      fire(player, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || (stacks.size() >= getConfig().maxTracked && !stacks.containsKey(target.uuid()))) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    Stacks old = stacks.get(target.uuid());
    int held = old == null || old.until() < now ? 0 : old.count();
    int next = Math.min(getConfig().rootStacks, held + byLevel(getConfig().stacksByLevel, use.level()));
    stacks.put(target.uuid(), new Stacks(next, now + getConfig().stackMillis / TICK_MILLIS));
    boolean player = target instanceof PlayerRef;
    boolean boss = !player && TargetRules.isBoss(target, getConfig().bossMaxHealth);
    boolean rooted = !boss && next >= getConfig().rootStacks && mayRoot(target, now);
    int ticks;
    if (rooted) {
      stacks.remove(target.uuid());
      ticks = player ? getConfig().playerRootTicks : (int) (getConfig().rootMillis / TICK_MILLIS);
      markRooted(target, now, player);
      root(target, player, ticks);
    } else {
      ticks = (int) (getConfig().stackMillis / TICK_MILLIS);
      slow(target, next, player, boss, ticks);
    }
    int shown = next;
    AxesKit.cue(this, target, AxesDeclarations.CUE_SLOWING_CLOCK, FxArgs.builder().number("stacks", shown)
            .number("rooted", rooted ? 1 : 0).number("ticks", ticks).build(), FxPriority.COMBAT, use.player(),
        () -> GearRigs.clock(this, target.location().add(0D, 0.05D, 0D), 0.5D + shown * 0.1D, 20, FxKind.AESTHETIC, use.player(), GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  private boolean mayRoot(LivingRef target, long now) {
    Long until = rootImmuneUntil.get(target.uuid());
    return until == null || until <= now;
  }

  private void markRooted(LivingRef target, long now, boolean player) {
    if (rootImmuneUntil.size() >= getConfig().maxTracked) {
      rootImmuneUntil.values().removeIf((Long until) -> until <= now);
    }
    long immune = (player ? getConfig().playerRootIntervalMillis : getConfig().rootMillis + getConfig().mobRootImmunityMillis) / TICK_MILLIS;
    rootImmuneUntil.put(target.uuid(), now + immune);
  }

  private void root(LivingRef target, boolean player, int ticks) {
    if (player) {
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().playerRootAmplifier));
      return;
    }
    TimePort time = TimePort.current();
    if (!time.entitiesAvailable() || !time.scale(target, 0D, ticks)) {
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().rootAmplifier));
    }
  }

  private void slow(LivingRef target, int count, boolean player, boolean boss, int ticks) {
    if (player || boss) {
      int cap = player ? getConfig().playerStackMaxAmplifier : getConfig().bossMaxAmplifier;
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, Math.min(cap, Math.max(0, count - 1))));
      return;
    }
    TimePort time = TimePort.current();
    if (!time.entitiesAvailable() || !time.scale(target, 1D / (1D + count * getConfig().tickSlowPerStack), ticks)) {
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, Math.max(0, count - 1)));
    }
  }

  @Override
  public void unregister() {
    stacks.clear();
    rootImmuneUntil.clear();
    super.unregister();
  }

  private record Stacks(int count, long until) {
  }

  @ConfigDescription("A thrown axe lands slow stacks; enough stacks root the target, once per window.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stacks one throw lands at levels 1, 2 and 3.", impact = "Higher values slow harder and root sooner.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Stacks that root the target in place.", impact = "Lower values root with fewer throws.")
    int rootStacks = 4;
    @ConfigDoc(value = "Tick-rate cut per stack on modded servers, where a creature's whole clock slows.", impact = "Higher values slow the creature harder per stack.")
    double tickSlowPerStack = 0.35D;
    @ConfigDoc(value = "Milliseconds stacks last after the last throw.", impact = "Higher values give more time for the next throw.")
    long stackMillis = 4_000L;
    @ConfigDoc(value = "How long a root holds a creature, in milliseconds.", impact = "Higher values hold the creature longer.")
    long rootMillis = 2_000L;
    @ConfigDoc(value = "Slowness amplifier of a root on a creature.", impact = "Higher values hold the creature firmer.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Milliseconds after a root ends before the same creature can be rooted again.", impact = "Higher values stop one creature being held for long.")
    long mobRootImmunityMillis = 6_000L;
    @ConfigDoc(value = "Milliseconds between roots on the same player, counted from the root.", impact = "Higher values give players a longer window between roots.")
    long playerRootIntervalMillis = 8_000L;
    @ConfigDoc(value = "Slowness amplifier of a root on a player.", impact = "Higher values slow a rooted player harder.")
    int playerRootAmplifier = 3;
    @ConfigDoc(value = "Ticks a root on a player lasts.", impact = "Higher values slow a rooted player for longer.")
    int playerRootTicks = 20;
    @ConfigDoc(value = "Highest slowness amplifier that stacks put on a player.", impact = "Higher values slow players harder between roots.")
    int playerStackMaxAmplifier = 1;
    @ConfigDoc(value = "Maximum health above which a creature counts as a boss and is never rooted.", impact = "Lower values spare more strong creatures.")
    double bossMaxHealth = 100D;
    @ConfigDoc(value = "Highest slowness amplifier that stacks put on a boss.", impact = "Higher values slow bosses harder.")
    int bossMaxAmplifier = 1;
    @ConfigDoc(value = "Most slowed creatures remembered at once.", impact = "Lower values bound memory in big fights.")
    int maxTracked = 256;
  }
}
