package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Chronos, first ability: when Unbreakable Pact holds the pickaxe at 1 durability, the wear it took
 * in the last stretch of time is wound back.
 */
public final class RewoundPick extends PairAbility<RewoundPick.Config> {
  private static final int MAX_ENTRIES = 512;
  private final Map<UUID, Deque<Wear>> history = new ConcurrentHashMap<>();

  public RewoundPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(PickaxeSignals.UNBREAKABLE_PACT);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    if (!ItemKinds.isPickaxe(e.item()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (PickaxeSignals.pactHeld(e)) {
      fire(player, null, player.location(), false, e);
      return;
    }
    if (e.isCancelled() || e.damage() <= 0) {
      return;
    }
    Deque<Wear> wear = history.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    wear.addLast(new Wear(System.currentTimeMillis(), e.damage()));
    while (wear.size() > MAX_ENTRIES) {
      wear.removeFirst();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    history.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    Deque<Wear> wear = history.remove(use.player().uuid());
    if (e == null || wear == null) {
      return Outcome.MISSED;
    }
    long since = System.currentTimeMillis() - byLevel(getConfig().windowMillisByLevel, use.level());
    int restored = 0;
    Iterator<Wear> entries = wear.descendingIterator();
    while (entries.hasNext()) {
      Wear entry = entries.next();
      if (entry.at() < since) {
        break;
      }
      restored += entry.damage();
    }
    ItemRef item = e.item();
    restored = Math.min(restored, item.damage());
    if (restored <= 0) {
      return Outcome.MISSED;
    }
    item.setDamage(item.damage() - restored);
    PlayerRef player = use.player();
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_REWIND, FxArgs.EMPTY, FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, () -> fx(player.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.REVERSE_PORTAL, 16, 0, 0.4D, 0, 0.4D, 0.05D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  record Wear(long at, int damage) {
  }

  @ConfigDescription("When Unbreakable Pact holds your pickaxe at 1 durability, its recent wear is wound back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back the wound back wear reaches at levels 1, 2 and 3, in milliseconds.", impact = "Higher values restore more durability.")
    long[] windowMillisByLevel = {30_000L, 60_000L, 120_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{1_200_000L, 900_000L, 600_000L};
    }
  }
}
