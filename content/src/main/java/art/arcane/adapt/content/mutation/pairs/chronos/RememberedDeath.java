package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Trag'oul, third ability: after Last Rites saves you, Deja Vu holds on to the hit that nearly killed
 * you, and that kind of damage hurts you far less for a while.
 */
public final class RememberedDeath extends PairAbility<RememberedDeath.Config> {
  private final Set<UUID> ready = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Memory> memories = new ConcurrentHashMap<>();

  public RememberedDeath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().memoryMillisByLevel, level), 0), 2);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    if (TragoulLastRites.DEATH_SAVE.isReady(player, System.currentTimeMillis())) {
      ready.add(player.uuid());
    } else {
      ready.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Memory memory = memories.get(player.uuid());
    if (memory == null || memory.cause() != e.cause()) {
      return;
    }
    if (memory.until() < System.currentTimeMillis()) {
      memories.remove(player.uuid(), memory);
      return;
    }
    e.setDamage(e.damage() * (1D - memory.cut()));
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && ready.remove(player.uuid()) && getActiveLevel(player) > 0
        && !TragoulLastRites.DEATH_SAVE.isReady(player, System.currentTimeMillis())) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().memoryMillisByLevel, use.level());
    memories.put(use.player().uuid(), new Memory(e.cause(), byLevel(getConfig().cutByLevel, use.level()),
        System.currentTimeMillis() + millis));
    return Outcome.lasting(use.player(), (int) (millis / 50L));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    ready.remove(e.player().uuid());
    memories.remove(e.player().uuid());
  }

  private record Memory(DamageCause cause, double cut, long until) {
  }

  @ConfigDescription("After Last Rites saves you, the kind of damage that nearly killed you hurts far less for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of that damage taken away at levels 1, 2 and 3.", impact = "Higher values make the remembered damage weaker.")
    double[] cutByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "How long the memory lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the protection longer.")
    long[] memoryMillisByLevel = {10_000L, 15_000L, 20_000L};
  }
}
