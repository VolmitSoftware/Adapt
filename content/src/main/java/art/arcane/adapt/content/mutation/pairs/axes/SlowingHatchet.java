package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Chronos, second ability: a thrown axe lands several Aberrant Touch stacks of slowness at once, enough
 * that a second throw roots the target in place.
 */
public final class SlowingHatchet extends PairAbility<SlowingHatchet.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Stacks> stacks = new ConcurrentHashMap<>();

  public SlowingHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/slowing_hatchet"), this::impact);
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

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (impact.hitEntity() instanceof LivingRef target && getActiveLevel(player) > 0
        && canDamageTarget(player, target)) {
      fire(player, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || (stacks.size() >= getConfig().maxTracked && !stacks.containsKey(target.uuid()))) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Stacks old = stacks.get(target.uuid());
    int held = old == null || old.until() < now ? 0 : old.count();
    int next = held + byLevel(getConfig().stacksByLevel, use.level());
    stacks.put(target.uuid(), new Stacks(next, now + getConfig().stackMillis));
    boolean rooted = next >= getConfig().rootStacks;
    int amplifier = rooted ? getConfig().rootAmplifier : Math.max(0, next - 1);
    int ticks = (int) ((rooted ? getConfig().rootMillis : getConfig().stackMillis) / 50L);
    TimePort time = TimePort.current();
    if (!time.entitiesAvailable() || !time.scale(target, rooted ? 0D : 1D / (1D + next * getConfig().tickSlowPerStack), ticks)) {
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, amplifier));
    }
    if (rooted) {
      stacks.remove(target.uuid());
    }
    Loc middle = target.location().add(0D, target.height() * 0.5D, 0D);
    AxesKit.cue(this, target, AxesDeclarations.CUE_SLOWING_CLOCK, FxArgs.builder().number("stacks", next)
            .number("rooted", rooted ? 1 : 0).number("ticks", ticks).build(), FxPriority.COMBAT, use.player(),
        () -> GearRigs.clock(this, target.location().add(0D, 0.05D, 0D), 0.5D + next * 0.1D, 20, FxKind.AESTHETIC, use.player(), GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  /** Stacks on {@code target} now. */
  int stacks(LivingRef target) {
    Stacks held = stacks.get(target.uuid());
    return held == null || held.until() < System.currentTimeMillis() ? 0 : held.count();
  }

  @Override
  public void unregister() {
    stacks.clear();
    super.unregister();
  }

  private record Stacks(int count, long until) {
  }

  @ConfigDescription("A thrown axe lands several Aberrant Touch stacks of slowness at once; enough stacks root the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stacks one throw lands at levels 1, 2 and 3.", impact = "Higher values slow harder and root sooner.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Stacks that root the target in place.", impact = "Lower values root with fewer throws.")
    int rootStacks = 4;
    @ConfigDoc(value = "Tick-rate cut per stack on modded servers, where the target's whole clock slows.", impact = "Higher values slow the target harder per stack.")
    double tickSlowPerStack = 0.35D;
    @ConfigDoc(value = "Milliseconds stacks last after the last throw.", impact = "Higher values give more time for the second throw.")
    long stackMillis = 4_000L;
    @ConfigDoc(value = "How long a root holds, in milliseconds.", impact = "Higher values hold the target longer.")
    long rootMillis = 2_000L;
    @ConfigDoc(value = "Slowness amplifier of a root.", impact = "Higher values hold the target firmer.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Most slowed creatures remembered at once.", impact = "Lower values bound memory in big fights.")
    int maxTracked = 256;
  }
}
