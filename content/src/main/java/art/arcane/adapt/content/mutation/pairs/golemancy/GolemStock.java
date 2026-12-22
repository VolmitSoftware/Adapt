package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemHomeChest;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeContainers;
import art.arcane.adapt.content.mutation.pairs.ChunkTickets;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A golem's building stock: its home chest, then every Deposit Node its owner registered within a radius of the work,
 * nearest first. A node in an unloaded chunk is loaded with a short chunk ticket for the withdrawal only. Each block
 * that could not be paid is counted as empty (every source was reached and had none) or unreachable (a source could not
 * be loaded, opened or found).
 */
public final class GolemStock implements BuildPayment {
  private final Adaptation<?> ability;
  private final PlayerRef owner;
  private final @Nullable GolemHandle home;
  private final WorldRef world;
  private final double x;
  private final double y;
  private final double z;
  private final double radius;
  private final int shortTicketTicks;
  private final Map<Id, Integer> empty = new LinkedHashMap<>();
  private final Map<Id, Integer> unreachable = new LinkedHashMap<>();
  private @Nullable InventoryRef paidFrom;
  private Lack lastLack = Lack.EMPTY;

  /** Pays the second half of a door or bed, which came with the item its first half used. */
  public static final BuildPayment PAIRED_HALF = new BuildPayment() {
    @Override
    public ItemRef take(ItemRef unit) {
      return unit.copyWithAmount(1);
    }

    @Override
    public void giveBack(ItemRef taken) {
    }
  };

  /** Whether a block type could be paid, and if not, why. */
  public enum Lack {
    NONE, EMPTY, UNREACHABLE
  }

  public GolemStock(Adaptation<?> ability, PlayerRef owner, @Nullable GolemHandle home, BlockRef center, double radius,
                    int shortTicketTicks) {
    this.ability = ability;
    this.owner = owner;
    this.home = home;
    this.world = center.world();
    this.x = center.x() + 0.5D;
    this.y = center.y() + 0.5D;
    this.z = center.z() + 0.5D;
    this.radius = radius;
    this.shortTicketTicks = shortTicketTicks;
  }

  /** Whether one item similar to {@code unit} is in reach, without taking it or counting a shortfall. */
  public Lack lack(ItemRef unit) {
    return visit(unit, false) == null ? lastLack : Lack.NONE;
  }

  @Override
  public @Nullable ItemRef take(ItemRef unit) {
    ItemRef taken = visit(unit, true);
    if (taken == null) {
      miss(unit.type(), lastLack);
    }
    return taken;
  }

  @Override
  public void giveBack(ItemRef taken) {
    InventoryRef source = paidFrom;
    if (source == null) {
      BuildPayment.give(owner, List.of(taken));
    } else {
      BuildPayment.container(source, owner).giveBack(taken);
    }
  }

  /** Counts one block of {@code type} that could not be paid for {@code lack}. */
  public void miss(Id type, Lack lack) {
    if (lack == Lack.UNREACHABLE) {
      unreachable.merge(type, 1, Integer::sum);
    } else if (lack == Lack.EMPTY) {
      empty.merge(type, 1, Integer::sum);
    }
  }

  /** Blocks per type that no reachable source had. */
  public Map<Id, Integer> empty() {
    return Map.copyOf(empty);
  }

  /** Blocks per type that could only have come from a source that could not be reached. */
  public Map<Id, Integer> unreachable() {
    return Map.copyOf(unreachable);
  }

  private @Nullable ItemRef visit(ItemRef unit, boolean taking) {
    boolean blocked = false;
    paidFrom = null;
    if (home != null && home.state().homeChest() != null) {
      InventoryRef chest = GolemHomeChest.inventory(home);
      if (chest == null) {
        blocked = true;
      } else {
        ItemRef found = from(chest, unit, taking);
        if (found != null) {
          return found;
        }
      }
    }
    for (GolemRoster.NodeEntry node : deposits()) {
      GolemAnchor at = node.block();
      int chunkX = at.x() >> 4;
      int chunkZ = at.z() >> 4;
      boolean ticketed = false;
      if (!world.isChunkLoaded(chunkX, chunkZ)) {
        if (!ChunkTickets.hold(world, chunkX, chunkZ, this)) {
          blocked = true;
          continue;
        }
        ticketed = true;
        world.loadChunkAsync(chunkX, chunkZ);
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
          releaseLater(chunkX, chunkZ);
          blocked = true;
          continue;
        }
      }
      try {
        BlockRef block = world.blockAt(at.x(), at.y(), at.z());
        InventoryRef inventory = AdaptApi.scheduler().owns(block.location()) && ability.canAccessChest(owner, block.location())
            ? NodeContainers.inventory(block).orElse(null) : null;
        if (inventory == null) {
          blocked = true;
          continue;
        }
        ItemRef found = from(inventory, unit, taking);
        if (found != null) {
          return found;
        }
      } finally {
        if (ticketed) {
          ChunkTickets.release(world, chunkX, chunkZ, this, true);
        }
      }
    }
    lastLack = blocked ? Lack.UNREACHABLE : Lack.EMPTY;
    return null;
  }

  private @Nullable ItemRef from(InventoryRef inventory, ItemRef unit, boolean taking) {
    if (!taking) {
      return inventory.containsAtLeast(unit, 1) ? unit : null;
    }
    ItemRef taken = BuildPayment.container(inventory, owner).take(unit);
    if (taken != null) {
      paidFrom = inventory;
    }
    return taken;
  }

  /** The owner's Deposit Nodes in this world within the radius, nearest first. */
  private List<GolemRoster.NodeEntry> deposits() {
    PlayerProfile profile = AdaptApi.isRunning() ? AdaptApi.players().find(owner.uuid()).orElse(null) : null;
    if (profile == null) {
      return List.of();
    }
    double reach = radius * radius;
    List<GolemRoster.NodeEntry> found = new ArrayList<>();
    for (GolemRoster.NodeEntry node : profile.section(GolemRoster.section()).nodes()) {
      GolemAnchor at = node.block();
      if (node.type() == NodeType.DEPOSIT && world.uid().equals(at.world()) && distanceSquared(at) <= reach) {
        found.add(node);
      }
    }
    found.sort(Comparator.comparingDouble((GolemRoster.NodeEntry node) -> distanceSquared(node.block())));
    return found;
  }

  private double distanceSquared(GolemAnchor at) {
    double dx = at.x() + 0.5D - x;
    double dy = at.y() + 0.5D - y;
    double dz = at.z() + 0.5D - z;
    return (dx * dx) + (dy * dy) + (dz * dz);
  }

  /** A chunk that did not load at once keeps its short ticket long enough to load, then lets go. */
  private void releaseLater(int chunkX, int chunkZ) {
    if (!AdaptApi.scheduler().runGlobal(() -> ChunkTickets.release(world, chunkX, chunkZ, this, true),
        Math.max(1, shortTicketTicks))) {
      ChunkTickets.release(world, chunkX, chunkZ, this, true);
    }
  }
}
