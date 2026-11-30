package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Excavation leading Enchanting, third ability: drop a cursed item into a hole you dug and fill it in. After a while
 * it works its way back up with its curses gone, as Curse Cleansing cleans it. An item still buried when the server
 * stops comes straight back up.
 */
public final class BuriedCurse extends PairAbility<BuriedCurse.Config> {
  private static final Set<Id> CURSES = Set.of(Id.minecraft("binding_curse"), Id.minecraft("vanishing_curse"));
  private static final int HOLES = 8;
  private final Map<UUID, Deque<Hole>> holes = new ConcurrentHashMap<>();
  private final Set<Buried> buried = ConcurrentHashMap.newKeySet();

  private record Hole(UUID world, int x, int y, int z, long until) {
  }

  private record Buried(Loc at, ItemRef item) {
  }

  public BuriedCurse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().minutesByLevel, level) * 60_000L, 0), 1);
    statLore(v, byLevel(getConfig().itemsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (Digging.shovelDig(e) && getActiveLevel(e.player()) > 0) {
      Deque<Hole> mine = holes.computeIfAbsent(e.player().uuid(), (UUID id) -> new ConcurrentLinkedDeque<>());
      BlockRef block = e.block();
      mine.addFirst(new Hole(block.world().uid(), block.x(), block.y(), block.z(),
          System.currentTimeMillis() + getConfig().holeMillis));
      while (mine.size() > HOLES) {
        mine.removeLast();
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    Deque<Hole> mine = holes.get(player.uuid());
    if (mine == null || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    for (Hole hole : mine) {
      if (hole.until() >= now && hole.world().equals(block.world().uid()) && hole.x() == block.x()
          && hole.z() == block.z() && (hole.y() == block.y() || hole.y() == block.y() - 1)) {
        fire(player, null, block.location(), false, block);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    holes.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (Buried item : new ArrayList<>(buried)) {
      surface(item);
    }
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef filled = context(BlockRef.class);
    if (filled == null) {
      return Outcome.MISSED;
    }
    Box cell = new Box(filled.x(), filled.y() - 1D, filled.z(), filled.x() + 1D, filled.y() + 1D, filled.z() + 1D);
    int limit = byLevel(getConfig().itemsByLevel, use.level());
    int taken = 0;
    long delay = byLevel(getConfig().minutesByLevel, use.level()) * 1200L;
    Loc up = filled.location().add(0.5D, 1.2D, 0.5D);
    for (EntityRef entity : filled.world().entitiesIn(cell, (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      if (taken >= limit || !(entity instanceof ItemEntityRef drop) || !cursed(drop.item())) {
        continue;
      }
      Buried item = new Buried(up, drop.item().copy());
      drop.remove();
      buried.add(item);
      AdaptApi.scheduler().runAt(up, () -> surface(item), delay);
      taken++;
    }
    return taken > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void surface(Buried item) {
    if (!buried.remove(item)) {
      return;
    }
    ItemRef clean = item.item().copy();
    for (Id curse : CURSES) {
      clean.removeEnchantment(curse);
    }
    item.at().world().dropItemNaturally(item.at().position(), clean);
    Fx.now(this, item.at(), FxPriority.TRANSITION, FxKind.AESTHETIC, null)
        .particle(Particles.ENCHANT, 16, 0, 0.3D, 0, 0.4D, 0.3D);
  }

  private static boolean cursed(ItemRef item) {
    for (Id curse : CURSES) {
      if (item.enchantmentLevel(curse) > 0) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("A cursed item buried in a hole you dug comes back up cleansed after a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Minutes an item stays buried at levels 1, 2 and 3.", impact = "Lower values cleanse faster.")
    int[] minutesByLevel = {3, 2, 1};
    @ConfigDoc(value = "Cursed items one filled hole cleanses at levels 1, 2 and 3.", impact = "Higher values cleanse more at once.")
    int[] itemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Milliseconds a dug hole stays yours to bury in.", impact = "Higher values let you come back later.")
    long holeMillis = 120_000L;
  }
}
