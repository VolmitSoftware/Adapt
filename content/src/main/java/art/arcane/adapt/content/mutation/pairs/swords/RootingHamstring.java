package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.world.TimePort;

/**
 * Swords leading Chronos, second ability: Hamstring slows build up like Aberrant Touch stacks, and enough of them on
 * one target root it in place with Aberrant Touch's root.
 */
public final class RootingHamstring extends PairAbility<RootingHamstring.Config> {
  private final Map<UUID, Stack> stacks = new ConcurrentHashMap<>();

  public RootingHamstring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(SwordsHamstring.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().rootMillisByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    SwordsHamstring hamstring = PairAbility.owned(SwordsHamstring.ID, SwordsHamstring.class);
    int level = getActiveLevel(player);
    if (level <= 0 || hamstring == null || SwordsKit.level(player, hamstring) <= 0 || !hamstring.isFleeing(target)) {
      return;
    }
    long now = System.currentTimeMillis();
    stacks.values().removeIf((Stack stack) -> stack.until() < now);
    Stack previous = stacks.get(target.uuid());
    int count = previous != null && previous.player().equals(player.uuid()) ? previous.count() + 1 : 1;
    if (count < byLevel(getConfig().hitsByLevel, level)) {
      if (stacks.size() < getConfig().maxTracked || previous != null) {
        stacks.put(target.uuid(), new Stack(player.uuid(), count, now + getConfig().stackMillis));
      }
      return;
    }
    stacks.remove(target.uuid());
    fire(player, target, target.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    stacks.values().removeIf((Stack stack) -> stack.player().equals(id));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.max(1L, byLevel(getConfig().rootMillisByLevel, use.level()) / 50L);
    TimePort time = TimePort.current();
    if (!time.entitiesAvailable() || !time.scale(target, 0D, ticks)) {
      ChronosRoot.root(target, ticks, getConfig().rootAmplifier);
    }
    cue(target.location().add(0, 0.2D, 0), FxCue.of(SwordsPairCues.ROOTING_HAMSTRING), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player(), (FxEmitter emitter) -> emitter
        .particle(Particles.REVERSE_PORTAL, 10, 0.3D, 0.1D, 0.3D, 0.02D, 0D));
    return Outcome.lasting(target, ticks);
  }

  private record Stack(UUID player, int count, long until) {
  }

  @ConfigDescription("Hamstring slows stack on one target, and enough of them root it in place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hamstring hits on one target that root it at levels 1, 2 and 3.", impact = "Lower values root targets sooner.")
    int[] hitsByLevel = {3, 3, 2};
    @ConfigDoc(value = "How long the root holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values pin the target longer.")
    long[] rootMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "How long one hamstring stack lasts without another, in milliseconds.", impact = "Higher values give more time to land the next hamstring.")
    long stackMillis = 6_000L;
    @ConfigDoc(value = "Slowness amplifier of the root; 6 is Slowness VII.", impact = "Higher values hold the target more firmly.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Most targets carrying stacks at once across all players.", impact = "Lower values bound the bookkeeping.")
    int maxTracked = 128;
  }
}
