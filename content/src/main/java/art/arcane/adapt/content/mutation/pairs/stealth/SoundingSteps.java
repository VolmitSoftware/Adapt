package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Excavation, third ability: while you sneak, Trap Sense also outlines the ore around you that Seismic
 * Ping would find.
 */
public final class SoundingSteps extends PairAbility<SoundingSteps.Config> {
  private static final Rgb ORE_BLUE = new Rgb(90, 170, 255);

  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  public SoundingSteps(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ore"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if ((next != null && now < next) || getActiveLevel(player) <= 0) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    scan(player, getActiveLevel(player));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking()) {
      nextPulse.remove(e.player().uuid());
      if (getActiveLevel(e.player()) > 0) {
        fire(e.player(), null, e.player().location(), false);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    nextPulse.remove(e.player().uuid());
    ViewerDisplayPort.current().clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    return scan(use.player(), use.level()) > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private int scan(PlayerRef player, int level) {
    int reach = (int) Math.round(byLevel(getConfig().reachByLevel, level));
    BlockRef center = player.world().blockAt(player.location());
    int reachSquared = reach * reach;
    int shown = 0;
    for (int x = -reach; x <= reach; x++) {
      for (int y = -reach; y <= reach; y++) {
        for (int z = -reach; z <= reach; z++) {
          if ((x * x) + (y * y) + (z * z) > reachSquared) {
            continue;
          }
          BlockRef block = center.relative(x, y, z);
          if (PickaxeVein.isOre(block.type())) {
            if (!StealthFx.box(getId().toString(), player, block, ORE_BLUE, getConfig().markerTicks)) {
              ViewerDisplayPort.current().showBlock(getId().toString(), "ore-" + block.x() + ":" + block.y() + ":" + block.z(),
                  player, block.location(), block.state(), ORE_BLUE, getConfig().markerTicks);
            }
            if (++shown >= getConfig().maxMarkers) {
              return shown;
            }
          }
        }
      }
    }
    return shown;
  }

  @Override
  public void unregister() {
    nextPulse.clear();
    ViewerDisplayPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  @ConfigDescription("While you sneak, the ore around you is outlined alongside your traps.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks of the ore outlines at levels 1, 2 and 3.", impact = "Higher values show ore farther away but scan more blocks.")
    double[] reachByLevel = {6D, 10D, 14D};
    @ConfigDoc(value = "Most ore blocks outlined per scan.", impact = "Bounds the outline work.")
    int maxMarkers = 24;
    @ConfigDoc(value = "How long an ore outline lasts, in ticks.", impact = "Keep it a little above the scan time so outlines do not flicker.")
    int markerTicks = 50;
    @ConfigDoc(value = "Time between two scans while you sneak, in milliseconds.", impact = "Lower values follow you more closely but scan more.")
    long pulseMillis = 2_000L;
  }
}
