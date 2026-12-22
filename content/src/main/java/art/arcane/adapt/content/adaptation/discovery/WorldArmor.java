package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** World Armor's armor from the hardness of the blocks around a player, applied under its owner's name. */
public final class WorldArmor {
  private static final String SLOT = "armor";
  private static final List<BlockPos> OFFSETS = createOffsets();

  private final Map<Id, Double> points = new ConcurrentHashMap<>();
  private final Adaptation<?> owner;
  private final Map<UUID, Double> applied;

  /** {@code applied} is the owner's per-player map of the armor it last applied. */
  public WorldArmor(Adaptation<?> owner, Map<UUID, Double> applied) {
    this.owner = owner;
    this.applied = applied;
  }

  /** The armor this owner last applied to the player; 0 when none. */
  public double applied(PlayerRef player) {
    return lerpSeed(applied.get(player.uuid()));
  }

  /** Moves the player's armor a step towards {@code target} and applies it. */
  public Change toward(PlayerRef player, double target) {
    UUID playerId = player.uuid();
    double before = lerpSeed(applied.get(playerId));
    double lerped = (before + 0.3D * (target - before));
    lerped = Double.isFinite(lerped) ? lerped : 0D;
    AdaptAttributeService.get().apply(player, owner.getId().toString(), SLOT, Attributes.ARMOR, lerped, AttributeOperation.ADD_VALUE);
    applied.put(playerId, lerped);
    return new Change(before, lerped);
  }

  public void remove(PlayerRef player) {
    AdaptAttributeService.get().remove(player, owner.getId().toString(), SLOT, Attributes.ARMOR);
    applied.remove(player.uuid());
  }

  public void forget(UUID playerId) {
    applied.remove(playerId);
  }

  public void clear() {
    applied.clear();
  }

  public boolean isEmpty() {
    return applied.isEmpty();
  }

  public Set<UUID> players() {
    return applied.keySet();
  }

  public double armorAt(Loc l, int level) {
    return sample(l, level).armor();
  }

  /** The armor the blocks around {@code l} give at {@code level}, with the most common of those blocks. */
  public Sample sample(Loc l, int level) {
    WorldRef world = l.world();
    if (world == null) {
      return Sample.NONE;
    }

    int centerX = l.blockX();
    int centerY = l.blockY();
    int centerZ = l.blockZ();
    int minY = world.minHeight();
    int maxY = world.maxHeight() - 1;
    LoadedChunkAccess chunkAccess = new LoadedChunkAccess(world, 5);
    Map<Id, Integer> seen = new HashMap<>();
    double armorValue = 0.0;
    int count = 0;

    for (BlockPos offset : OFFSETS) {
      int blockX = centerX + offset.x();
      int blockY = centerY + offset.y();
      int blockZ = centerZ + offset.z();
      if (blockY < minY || blockY > maxY || !chunkAccess.canRead(blockX, blockZ)) {
        continue;
      }

      BlockRef block = world.blockAt(blockX, blockY, blockZ);
      Id material = block.type();
      if (material.isAir() || block.isLiquid()) {
        continue;
      }

      count++;
      seen.merge(material, 1, Integer::sum);
      armorValue += points.computeIfAbsent(material, (Id type) -> computeArmorPoints(type, AdaptApi.platform().host().items()));
    }

    return new Sample(scaleArmor(armorValue, count, level), dominant(seen));
  }

  static @Nullable Id dominant(Map<Id, Integer> seen) {
    Id best = null;
    int most = 0;
    for (Map.Entry<Id, Integer> entry : seen.entrySet()) {
      if (entry.getValue() > most) {
        best = entry.getKey();
        most = entry.getValue();
      }
    }
    return best;
  }

  static int scanBlockCount() {
    return OFFSETS.size();
  }

  public static double computeArmorPoints(Id material, ItemOps items) {
    if (!items.isBlock(material)) {
      return 0D;
    }
    return computeArmorPoints(items.blastResistance(material), items.blockHardness(material));
  }

  static double computeArmorPoints(double blastResistance, double hardness) {
    double points = Math.log(Math.min(2000D, blastResistance * blastResistance))
        + Math.log((hardness < 0D ? 50D : Math.min(50D, hardness + 25D)) * 0.33D);
    return Double.isFinite(points) && points > 0D ? points : 0D;
  }

  /** The most armor the rock around a player gives at {@code level}: every sampled block as hard as bedrock. */
  static double maximumArmor(int level) {
    return scaleArmor(computeArmorPoints(2000D, -1D), 1, level);
  }

  static double scaleArmor(double armorValue, int count, int level) {
    if (count <= 0 || armorValue <= 0D || level <= 0) {
      return 0D;
    }

    return Math.min((armorValue / count) * (level / 2D) * 0.65D, 10D);
  }

  static double lerpSeed(Double previous) {
    return previous == null || !Double.isFinite(previous) ? 0D : previous;
  }

  private static List<BlockPos> createOffsets() {
    int radius = 5;
    int reach = radius * radius * radius;
    List<BlockPos> offsets = new ArrayList<>(1331);
    for (int x = -radius; x <= radius; x++) {
      for (int z = -radius; z <= radius; z++) {
        for (int y = -radius; y <= radius; y++) {
          if (x * x + z * z + y * y <= reach) {
            offsets.add(new BlockPos(x, y, z));
          }
        }
      }
    }
    return List.copyOf(offsets);
  }

  /** Remembers per chunk whether this thread may read it, for one scan around a center. */
  private static final class LoadedChunkAccess {
    private final WorldRef world;
    private final long[] chunkKeys;
    private final boolean[] accessible;
    private int size;

    private LoadedChunkAccess(WorldRef world, int blockRadius) {
      this.world = world;
      int chunkRadius = (Math.max(0, blockRadius) + 15) >> 4;
      int diameter = (chunkRadius * 2) + 1;
      chunkKeys = new long[diameter * diameter];
      accessible = new boolean[chunkKeys.length];
    }

    private boolean canRead(int blockX, int blockZ) {
      int chunkX = blockX >> 4;
      int chunkZ = blockZ >> 4;
      long key = (((long) chunkX) << 32) ^ (chunkZ & 0xffffffffL);
      for (int i = 0; i < size; i++) {
        if (chunkKeys[i] == key) {
          return accessible[i];
        }
      }
      boolean canRead = AdaptApi.scheduler().owns(world, chunkX, chunkZ) && world.isChunkLoaded(chunkX, chunkZ);
      if (size < chunkKeys.length) {
        chunkKeys[size] = key;
        accessible[size] = canRead;
        size++;
      }
      return canRead;
    }
  }

  /** The armor applied before and after one update. */
  public record Change(double before, double after) {
  }

  /** What one scan of the shell found: its armor, and its most common block, null when it held none. */
  public record Sample(double armor, @Nullable Id block) {
    static final Sample NONE = new Sample(0D, null);
  }
}
