package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stealth leading Trag'oul, first ability: a mob you kill with an unseen hit rises as a Skeletal Servant for a short
 * time, no bones needed. The servant joins your pack as any other does; this ability keeps its own few at once.
 */
public final class SilentHarvest extends PairAbility<SilentHarvest.Config> {
  private final Map<UUID, Strike> unseen = new ConcurrentHashMap<>();
  private final Map<UUID, List<MobRef>> risen = new ConcurrentHashMap<>();

  public SilentHarvest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().servantMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().maxServantsByLevel, level), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || TragoulSkeletalServant.isServant(combat.target())
        || !StealthKit.unseenBy(combat.attacker(), combat.target())) {
      return;
    }
    if (unseen.size() > getConfig().maxTracked) {
      unseen.clear();
    }
    unseen.put(combat.target().uuid(), new Strike(combat.attacker().uuid(), System.currentTimeMillis()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Strike strike = unseen.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || strike == null || killer == null || !killer.uuid().equals(strike.player())
        || System.currentTimeMillis() - strike.at() > getConfig().strikeMillis || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location(), false, e.entity().location());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    risen.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    PlayerRef player = use.player();
    TragoulSkeletalServant servants = StealthKit.enabled(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    if (at == null || servants == null) {
      return Outcome.MISSED;
    }
    List<MobRef> mine = risen.computeIfAbsent(player.uuid(), (UUID id) -> new CopyOnWriteArrayList<>());
    mine.removeIf((MobRef servant) -> !servant.isValid() || servant.isDead());
    if (mine.size() >= byLevel(getConfig().maxServantsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().servantMillisByLevel, use.level()) / 50L);
    MobRef servant = servants.raise(player, at, Math.max(1, servants.getActiveLevel(player)), ticks);
    if (servant == null) {
      return Outcome.MISSED;
    }
    mine.add(servant);
    cue(at, FxCue.of(StealthDeclarations.cue("silent_rise")), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
        });
    return Outcome.lasting(servant, ticks);
  }

  @Override
  public void unregister() {
    unseen.clear();
    risen.clear();
    super.unregister();
  }

  private record Strike(UUID player, long at) {
  }

  @ConfigDescription("A mob you kill with an unseen hit rises as a Skeletal Servant for a short time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the risen servant stays at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep it fighting longer.")
    long[] servantMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Most servants this ability keeps risen at once at levels 1, 2 and 3.", impact = "Higher values raise a bigger silent pack.")
    int[] maxServantsByLevel = {1, 2, 3};
    @ConfigDoc(value = "How recent the unseen hit must be when the mob dies, in milliseconds.", impact = "Higher values count kills that bled out later.")
    long strikeMillis = 1_000L;
    @ConfigDoc(value = "Struck mobs tracked at once before the record is cleared.", impact = "Bounds memory.")
    int maxTracked = 4096;
  }
}
