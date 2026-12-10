package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocks an ability raises for a short while and takes down again. While they stand they cannot be broken, pushed
 * or blown up, so they never drop. The owner forwards its block events here. Where declared blocks are registered the
 * wall is {@code adapt:rampart_earth} wearing the look of {@code type}, which is unbreakable, immovable and blast-proof
 * by itself and removes itself on its own scheduled tick when given a lifetime. Elsewhere a block that falls stands
 * as a look-alike that does not, so no piece can drop out of the guarded spot and stay behind.
 */
final class TempWall {
  private static final int FORMING_TICKS = 5;
  private static final Map<String, String> STAND_INS = Map.of("sand", "sandstone", "red_sand", "red_sandstone",
      "suspicious_sand", "sandstone", "gravel", "coarse_dirt", "suspicious_gravel", "coarse_dirt");
  private static final Set<String> FALLING = Set.of("anvil", "chipped_anvil", "damaged_anvil", "dragon_egg",
      "pointed_dripstone", "scaffolding");
  private final Map<Spot, Id> standing = new ConcurrentHashMap<>();
  private final Set<Spot> registered = ConcurrentHashMap.newKeySet();

  /** Raises {@code type} at the block where the player may build; false when the spot is taken or protected. */
  boolean raise(PairAbility<?> owner, PlayerRef player, BlockRef block, Id type) {
    return raise(owner, player, block, type, 0);
  }

  /** As {@link #raise(PairAbility, PlayerRef, BlockRef, Id)}; a registered wall removes itself after {@code lifetimeTicks}. */
  boolean raise(PairAbility<?> owner, PlayerRef player, BlockRef block, Id type, int lifetimeTicks) {
    if (!block.type().isAir() || !owner.canBlockPlace(player, block.location())) {
      return false;
    }
    Spot spot = Spot.of(block);
    if (GuardFx.registered() && BlockingDeclarations.RAMPART_EARTH.place(block, lifetimeTicks)) {
      BlockingDeclarations.RAMPART_EARTH.write(block, type.toString());
      registered.add(spot);
      stand(spot, block, type);
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (BlockingDeclarations.RAMPART_EARTH.is(block)) {
          BlockingDeclarations.RAMPART_EARTH.setState(block, "phase", 1);
        }
      }, FORMING_TICKS);
      return true;
    }
    Id standIn = standIn(type);
    if (standIn == null) {
      return false;
    }
    block.setType(standIn, false);
    stand(spot, block, standIn);
    return true;
  }

  /** What stands in for {@code type} where blocks are not registered: itself unless it falls; null when nothing can. */
  static @Nullable Id standIn(Id type) {
    if (!Id.MINECRAFT.equals(type.namespace())) {
      return type;
    }
    String path = type.path();
    if (path.endsWith("_concrete_powder")) {
      return Id.minecraft(path.substring(0, path.length() - "_powder".length()));
    }
    String look = STAND_INS.get(path);
    if (look != null) {
      return Id.minecraft(look);
    }
    return FALLING.contains(path) ? null : type;
  }

  /** Takes the block down; true when it still stood as {@code type}, or as a registered wall that may have gone itself. */
  boolean lower(BlockRef block, Id type) {
    Spot spot = Spot.of(block);
    if (standing.remove(spot) == null) {
      return false;
    }
    TemporaryBlocks.release(block);
    if (registered.remove(spot)) {
      BlockingDeclarations.RAMPART_EARTH.remove(block);
      return true;
    }
    if (!type.equals(block.type()) && !block.type().equals(standIn(type))) {
      return false;
    }
    block.setType(Id.minecraft("air"), false);
    return true;
  }

  private void stand(Spot spot, BlockRef block, Id type) {
    standing.put(spot, type);
    TemporaryBlocks.hold(block);
  }

  boolean stands(BlockRef block) {
    return standing.containsKey(Spot.of(block));
  }

  void guard(BlockBreakEvent e) {
    if (stands(e.block())) {
      e.setCancelled(true);
    }
  }

  void guard(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (stands(block)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  void spare(List<BlockRef> exploded) {
    exploded.removeIf(this::stands);
  }

  /** Takes every standing block down; call when the owner stops. */
  void clear() {
    for (Map.Entry<Spot, Id> stood : standing.entrySet()) {
      BlockRef block = stood.getKey().world().blockAt(stood.getKey().pos());
      Id type = stood.getValue();
      AdaptApi.scheduler().runAt(block.location(), () -> lower(block, type));
    }
  }

  private record Spot(WorldRef world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world(), block.pos());
    }
  }
}
