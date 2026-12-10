package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Lifting a trap Trap Sense outlines: the block is taken without its trigger running and handed over as its item. */
final class TrapLift {
  static final Set<String> WIRES = Set.of("tripwire", "tripwire_hook");
  static final Set<String> CHESTS = Set.of("trapped_chest");
  static final Set<String> SCULK = Set.of("sculk_sensor", "calibrated_sculk_sensor", "sculk_shrieker");
  static final Rgb LIFTABLE = new Rgb(232, 196, 92);
  private static final int MAX_SAMPLES = 2048;
  private static final int MAX_MARKS = 24;
  private static final Map<String, String> ITEMS = Map.of("tripwire", "string");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");

  private TrapLift() {
  }

  /** Whether {@code type} is a pressure plate or tripwire part. */
  static boolean wireOrPlate(Id type) {
    return type != null && type.isMinecraft() && (WIRES.contains(type.path()) || type.path().endsWith("_pressure_plate"));
  }

  /** Whether {@code type} is sculk {@code tool} may lift: like vanilla, only Silk Touch takes a sensor or shrieker whole. */
  static boolean sculk(Id type, ItemRef tool) {
    return type != null && type.isMinecraft() && SCULK.contains(type.path()) && tool != null
        && tool.enchantmentLevel(SILK_TOUCH) > 0;
  }

  /** Whether protections let the player take the block, asked as a break of every protection plugin. */
  static boolean mayLift(Adaptation<?> owner, PlayerRef player, BlockRef block) {
    return owner.canBlockBreak(player, block.location()) && ProtectionProbes.attemptBlockBreakProbe(player, block);
  }

  /** The item a lifted {@code type} gives back. */
  static Id item(Id type) {
    String path = ITEMS.get(type.path());
    return path == null ? type : Id.minecraft(path);
  }

  /** Whether the block holds no items, or is no container. */
  static boolean empty(BlockRef block) {
    InventoryRef container = block.container();
    if (container == null) {
      return true;
    }
    for (ItemRef slot : container.contents()) {
      if (slot != null && !slot.isEmpty()) {
        return false;
      }
    }
    return true;
  }

  /**
   * Outlines, for {@code player} alone, the blocks within {@code radius} that {@code liftable} accepts, each for
   * {@code ticks}; does nothing where the player's client draws no marks.
   */
  static void outline(Object owner, String channel, PlayerRef player, int radius, Predicate<BlockRef> liftable,
                      Rgb color, int ticks) {
    if (!MarkPort.current().renders(player)) {
      return;
    }
    BlockScan.around(player.location()).radius(radius).denseRadius(radius).maxSamples(MAX_SAMPLES).seed(0)
        .maxResults(MAX_MARKS)
        .matching((Id type) -> wireOrPlate(type) || SCULK.contains(type.path()) || CHESTS.contains(type.path()))
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player, () -> {
          for (BlockScan.Match match : result.matches()) {
            BlockRef block = result.world().blockAt(match.x(), match.y(), match.z());
            if (liftable.test(block)) {
              StealthFx.box(channel, player, block, color, ticks);
            }
          }
        }))
        .build().submit(owner, player.uuid());
  }

  /** Clears the block without updating its neighbours and gives its item to the player. */
  static void lift(PlayerRef player, BlockRef block) {
    Id type = block.type();
    block.setType(Id.minecraft("air"), false);
    ItemRef item = AdaptApi.platform().host().items().create(item(type));
    UnarmedFx.flyIn(item, block.center(), player);
    for (ItemRef left : player.inventory().addItem(item)) {
      player.world().dropItem(block.center().position(), left);
    }
  }
}
