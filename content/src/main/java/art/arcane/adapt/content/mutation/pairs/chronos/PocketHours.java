package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.FurnaceRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Crafting, second ability: the furnaces, smokers and blast furnaces you opened lately stay in your
 * time aura's reach while you are nearby, cooking faster even out of the aura's own radius.
 */
public final class PocketHours extends AuraPulse<PocketHours.Config> {
  private static final int PULSE_TICKS = 100;
  private final Map<UUID, Deque<Opened>> opened = new ConcurrentHashMap<>();

  public PocketHours(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("smoker"), PULSE_TICKS * 50L);
    requires(ChronosAccelerate.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().paceByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    BlockRef holder = e.holderBlock();
    PlayerRef player = e.player();
    if (e.isCancelled() || holder == null || !ChronosAccelerate.FURNACE_TYPES.contains(holder.type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    Deque<Opened> stations = opened.computeIfAbsent(player.uuid(), (UUID unused) -> new ArrayDeque<>());
    synchronized (stations) {
      stations.removeIf((Opened station) -> station.block().equals(holder));
      if (stations.size() >= getConfig().maxStations) {
        stations.pollFirst();
      }
      stations.addLast(new Opened(holder, System.currentTimeMillis()));
    }
  }

  @Override
  protected void pulse(PlayerRef player, double radius) {
    Deque<Opened> stations = opened.get(player.uuid());
    if (stations == null) {
      return;
    }
    List<BlockRef> near = new ArrayList<>();
    long oldest = System.currentTimeMillis() - getConfig().memoryMillis;
    Loc at = player.location();
    double reach = getConfig().reach * getConfig().reach;
    synchronized (stations) {
      stations.removeIf((Opened station) -> station.at() < oldest
          || !ChronosAccelerate.FURNACE_TYPES.contains(station.block().type()));
      for (Opened station : stations) {
        Loc where = station.block().location();
        if (where.sameWorld(at) && where.distanceSquared(at) <= reach) {
          near.add(station.block());
        }
      }
    }
    if (!near.isEmpty()) {
      fire(player, null, at, false, new Stations(near));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Stations stations = context(Stations.class);
    if (stations == null) {
      return Outcome.MISSED;
    }
    boolean cooked = false;
    for (BlockRef block : stations.blocks()) {
      FurnaceRef furnace = block.furnace().orElse(null);
      if (furnace == null) {
        continue;
      }
      int jump = (int) Math.round(furnace.cookTimeTotal() * getConfig().cookShare
          * byLevel(getConfig().paceByLevel, use.level()));
      if (ChronosFidelity.accelerate(block, 1D + (jump / (double) PULSE_TICKS), PULSE_TICKS)) {
        ChronosFidelity.line(use.player(), "pocket-hours-" + block.x() + "," + block.y() + "," + block.z(),
            use.player().location().add(0D, 1D, 0D), block.location().add(0.5D, 0.5D, 0.5D), ChronosFidelity.CHRONO,
            PULSE_TICKS);
        ChronosAccelerate.stationFx(this, block.world(), block.x(), block.y(), block.z(), true, use.player());
        cooked = true;
      } else if (ChronosAura.advanceFurnace(this, use.player(), block, furnace, jump)) {
        ChronosAccelerate.stationFx(this, block.world(), block.x(), block.y(), block.z(), true, use.player());
        cooked = true;
      }
    }
    return cooked ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    opened.remove(e.player().uuid());
  }

  private record Opened(BlockRef block, long at) {
  }

  private record Stations(List<BlockRef> blocks) {
  }

  @ConfigDescription("Furnaces you opened lately cook faster while you stay near them with your time aura.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times the aura's usual pace those stations cook at for levels 1, 2 and 3.", impact = "Higher values cook faster.")
    double[] paceByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Share of a smelt moved ahead per pulse at a pace of 1.", impact = "Higher values cook faster.")
    double cookShare = 0.1D;
    @ConfigDoc(value = "Most stations remembered per player.", impact = "Higher values keep more stations going.")
    int maxStations = 6;
    @ConfigDoc(value = "How long an opened station is remembered, in milliseconds.", impact = "Higher values keep stations going longer.")
    long memoryMillis = 300_000L;
    @ConfigDoc(value = "How near you must stay to a station, in blocks.", impact = "Higher values let you roam farther.")
    double reach = 32D;
  }
}
