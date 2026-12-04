package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chronos leading Discovery, second ability: a suspicious block you finish brushing inside your time aura may give
 * up a second find, and at the top level it always does.
 */
public final class PatientBrush extends PairAbility<PatientBrush.Config> {
  private static final long FIND_WINDOW_MILLIS = 500L;
  private static final double FIND_REACH = 1.5D;
  private final Map<Loc, Brushed> brushed = new ConcurrentHashMap<>();

  public PatientBrush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
    requires(ChronosAccelerate.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().secondFindChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBrushEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || AuraKit.auraRadius(player) <= 0D) {
      return;
    }
    long now = System.currentTimeMillis();
    brushed.values().removeIf((Brushed old) -> now - old.at() > FIND_WINDOW_MILLIS);
    if (brushed.size() < getConfig().maxPending) {
      brushed.put(key(e.block().location()), new Brushed(player, now));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemSpawnEvent e) {
    if (brushed.isEmpty() || e.isCancelled()) {
      return;
    }
    Brushed brush = takeNear(e.location());
    if (brush != null && System.currentTimeMillis() - brush.at() <= FIND_WINDOW_MILLIS && brush.player().isOnline()) {
      fire(brush.player(), null, e.location(), false, e.item());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef find = context(ItemEntityRef.class);
    if (find == null || find.item().isEmpty()
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().secondFindChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Loc at = find.location();
    ItemRef copy = find.item().copy();
    Loc risen = at.add(0D, 0.8D, 0D);
    if (ChronosFidelity.fly(copy, at, risen)) {
      ChronosFidelity.accent(this, risen, ChronosCues.SAND_POUR, FxArgs.EMPTY, use.player());
      AdaptApi.scheduler().runAt(at, () -> at.world().dropItem(risen.position(), copy), 8L);
      return Outcome.INSTANT;
    }
    at.world().dropItem(at.position(), copy);
    return Outcome.INSTANT;
  }

  /** The brush whose block the find spawned beside: vanilla drops it on the brushed face, one block out. */
  private @Nullable Brushed takeNear(Loc spawned) {
    for (Map.Entry<Loc, Brushed> entry : brushed.entrySet()) {
      Loc block = entry.getKey();
      if (block.sameWorld(spawned) && block.add(0.5D, 0.5D, 0.5D).distanceSquared(spawned) <= FIND_REACH * FIND_REACH
          && brushed.remove(block, entry.getValue())) {
        return entry.getValue();
      }
    }
    return null;
  }

  private static Loc key(Loc at) {
    return new Loc(at.world(), at.blockX(), at.blockY(), at.blockZ());
  }

  private record Brushed(PlayerRef player, long at) {
  }

  @ConfigDescription("Brushing inside your time aura can turn up a second find.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a second find at levels 1, 2 and 3.", impact = "Higher values give more finds.")
    double[] secondFindChanceByLevel = {0.25D, 0.4D, 1D};
    @ConfigDoc(value = "Most finished brushes waiting for their find at once.", impact = "Higher values follow more brushes at a small memory cost.")
    int maxPending = 64;
  }
}
