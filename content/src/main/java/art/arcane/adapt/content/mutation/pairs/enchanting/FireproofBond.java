package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuoyancyPort;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Nether, second ability: items you Soul Linked that drop near you never burn in lava or fire,
 * a few at a time.
 */
public final class FireproofBond extends PairAbility<FireproofBond.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final long WINDOW_MILLIS = 60_000L;

  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public FireproofBond(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemSpawnEvent e) {
    ItemEntityRef drop = e.item();
    ItemRef item = drop.item();
    if (item == null || !EnchantingSoulVault.linked(item)) {
      return;
    }
    PlayerRef owner = nearestHolder(e.location());
    if (owner != null) {
      fire(owner, null, e.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemSpawnEvent e = context(ItemSpawnEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Window window = windows.get(use.player().uuid());
    if (window == null || now - window.start() > WINDOW_MILLIS) {
      window = new Window(now, 0);
    }
    if (window.count() >= byLevel(getConfig().itemsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    windows.put(use.player().uuid(), new Window(window.start(), window.count() + 1));
    ItemEntityRef drop = e.item();
    drop.setInvulnerable(true);
    drop.setFireTicks(0);
    BuoyancyPort floats = BuoyancyPort.current();
    if (floats.available()) {
      floats.buoyant(drop, LAVA, 0);
    }
    return Outcome.INSTANT;
  }

  private @Nullable PlayerRef nearestHolder(Loc at) {
    double r = getConfig().ownerRadius;
    PlayerRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef near : at.world().nearbyEntities(at.position(), r, r, r)) {
      if (near instanceof PlayerRef player
          && (player.isDead() ? getActiveDeathLevel(player) : getActiveLevel(player)) > 0) {
        double distance = player.location().position().distanceSquared(at.position());
        if (distance < best) {
          best = distance;
          nearest = player;
        }
      }
    }
    return nearest;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    windows.remove(e.player().uuid());
  }

  private record Window(long start, int count) {
  }

  @ConfigDescription("Soul Linked items that drop near you never burn in lava or fire.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Linked items protected each minute at levels 1, 2 and 3.", impact = "Higher values protect more items.")
    int[] itemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from a dropped linked item that its owner may stand.", impact = "Higher values protect drops farther away.")
    double ownerRadius = 16D;
  }
}
