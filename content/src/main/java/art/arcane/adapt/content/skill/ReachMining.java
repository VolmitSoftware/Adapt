package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.item.Tools;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mines blocks past vanilla reach for versions without the block reach attribute. The client sends a swing for an
 * attack that hits nothing, at most once every {@link #SWING_TICKS} ticks, and nothing while the button is held; each
 * swing at a block past vanilla reach therefore counts the ticks since the last swing at it, capped at that interval,
 * so swinging as often as the client allows mines at the vanilla speed of holding the button.
 */
public final class ReachMining {
  static final double VANILLA_REACH = 4.5D;
  static final int SWING_TICKS = 10;
  private static final double ENTITY_REACH = 3D;
  static final int RESET_TICKS = 2 * SWING_TICKS;
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id AQUA_AFFINITY = Id.minecraft("aqua_affinity");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id MINING_FATIGUE = Id.minecraft("mining_fatigue");
  private static final Id WATER = Id.minecraft("water");
  private static final Map<String, Double> PICKAXE_SPEEDS = Map.of(
      "wooden_pickaxe", 2D, "stone_pickaxe", 4D, "iron_pickaxe", 6D, "diamond_pickaxe", 8D,
      "netherite_pickaxe", 9D, "golden_pickaxe", 12D);
  private static final double UNKNOWN_PICKAXE_SPEED = 6D;

  private final Map<UUID, Progress> progress = new ConcurrentHashMap<>();

  /**
   * Adds the swing's mining progress to the block the player looks at between vanilla reach and {@code reach} blocks
   * past it; returns that block with its share mined so far, 1 or more once it is mined through, or null for none.
   */
  @Nullable Swing swing(PlayerRef player, ItemRef tool, double reach, long tick) {
    BlockRef block = target(player, reach);
    if (block == null || player.gameMode() != GameMode.SURVIVAL) {
      progress.remove(player.uuid());
      return null;
    }
    double delta = breakDelta(player, tool, block);
    if (delta <= 0D) {
      progress.remove(player.uuid());
      return null;
    }
    Progress previous = progress.get(player.uuid());
    boolean continuing = previous != null && previous.pos().equals(block.pos()) && tick - previous.tick() <= RESET_TICKS;
    double mined = continuing ? previous.mined() + Math.min(SWING_TICKS, Math.max(0L, tick - previous.tick())) * delta : delta;
    if (mined >= 1D) {
      progress.remove(player.uuid());
    } else {
      progress.put(player.uuid(), new Progress(block.pos(), tick, mined));
    }
    return new Swing(block, mined);
  }

  void forget(UUID player) {
    progress.remove(player);
  }

  private static @Nullable BlockRef target(PlayerRef player, double reach) {
    if (reach <= 0D) {
      return null;
    }
    Loc eye = player.eyeLocation();
    BlockHit hit = player.world().rayTraceBlockHit(eye.position(), eye.direction(), VANILLA_REACH + reach, false);
    if (hit == null || hit.position().distance(eye.position()) <= VANILLA_REACH) {
      return null;
    }
    RayHit struck = player.world().rayTraceEntityHit(eye.position(), eye.direction(), ENTITY_REACH, 0D,
        (EntityRef entity) -> !entity.uuid().equals(player.uuid()));
    return struck == null ? hit.block() : null;
  }

  /** Vanilla's share of the block broken per tick of holding the button with {@code tool}. */
  public static double breakDelta(PlayerRef player, ItemRef tool, BlockRef block) {
    float hardness = block.hardness();
    if (hardness < 0F) {
      return 0D;
    }
    if (hardness == 0F) {
      return 1D;
    }
    double speed = Tools.claims(ToolKind.PICKAXE, block.type()) || block.state().isCorrectTool(tool)
        ? pickaxeSpeed(tool) : 1D;
    int efficiency = tool.enchantmentLevel(EFFICIENCY);
    if (speed > 1D && efficiency > 0) {
      speed += efficiency * efficiency + 1;
    }
    EffectInstance haste = player.effect(HASTE);
    if (haste != null) {
      speed *= 1D + 0.2D * (haste.amplifier() + 1);
    }
    EffectInstance fatigue = player.effect(MINING_FATIGUE);
    if (fatigue != null) {
      speed *= switch (fatigue.amplifier()) {
        case 0 -> 0.3D;
        case 1 -> 0.09D;
        case 2 -> 0.0027D;
        default -> 8.1E-4D;
      };
    }
    if (player.world().blockAt(player.eyeLocation()).type().equals(WATER)
        && player.equipment(EquipmentSlot.HEAD).enchantmentLevel(AQUA_AFFINITY) <= 0) {
      speed /= 5D;
    }
    if (!player.isOnGround()) {
      speed /= 5D;
    }
    return speed / hardness / (block.isPreferredTool(tool) ? 30D : 100D);
  }

  private static double pickaxeSpeed(ItemRef tool) {
    return PICKAXE_SPEEDS.getOrDefault(tool.type().path(), UNKNOWN_PICKAXE_SPEED);
  }

  record Swing(BlockRef block, double mined) {
    boolean broken() {
      return mined >= 1D;
    }

    int crackStage() {
      return (int) Math.max(0D, Math.min(9D, Math.floor(mined * 10D)));
    }
  }

  private record Progress(BlockPos pos, long tick, double mined) {
  }
}
