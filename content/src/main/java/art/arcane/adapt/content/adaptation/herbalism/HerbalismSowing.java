package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityCharge;
import art.arcane.adapt.api.ability.AbilityRefundReason;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.item.CarriedTool;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Seed Sower's planting: fills empty farmland (soul sand for nether wart) in a square around an origin block with seeds
 * taken from one stack, paying the seed cost and rolling everything back when the cost cannot settle.
 */
public final class HerbalismSowing {
  private static final long SEED_FLIGHT_TICKS = 8L;
  private static final Set<Id> TILLABLE = Set.of(Id.minecraft("dirt"), Id.minecraft("grass_block"));
  private final Adaptation<?> owner;

  /** The stack seeds come from. */
  public interface SeedStack {
    ItemRef read();

    void write(ItemRef item);
  }

  /**
   * One planting run: {@code reserve} seeds stay in the stack; {@code tills} turns bare dirt and grass to farmland with
   * a hoe the player carries, one durability per block.
   */
  public record Request(PlayerRef player, BlockRef origin, SeedStack seeds, Id seedType, Id cropType, int radius,
                        int maxCrops, int reserve, boolean tills) {
  }

  public HerbalismSowing(Adaptation<?> owner) {
    this.owner = owner;
  }

  public static SeedStack mainHand(PlayerRef player) {
    return new SeedStack() {
      @Override
      public ItemRef read() {
        return player.inventory().mainHand();
      }

      @Override
      public void write(ItemRef item) {
        player.inventory().setMainHand(item);
      }
    };
  }

  public static SeedStack slot(PlayerRef player, int slot) {
    return new SeedStack() {
      @Override
      public ItemRef read() {
        return player.inventory().item(slot);
      }

      @Override
      public void write(ItemRef item) {
        player.inventory().setItem(slot, item);
      }
    };
  }

  public static boolean ownsPlantingTarget(PlayerRef player, Loc location) {
    return !AdaptApi.scheduler().isRegionized()
        || (AdaptApi.scheduler().owns(player) && AdaptApi.scheduler().owns(location));
  }

  static boolean acceptsPlantingSettlement(boolean defaultConsumed, boolean defaultCostSuppressed, boolean settled) {
    return defaultConsumed || (defaultCostSuppressed && settled);
  }

  /** What one planting run sowed: {@code paying} of the {@code planted} spots were not sown or broken there lately. */
  public record Sown(int planted, int paying) {
    static final Sown NONE = new Sown(0, 0);
  }

  /** Plants and returns the counts, or {@link Sown#NONE} when nothing was planted or the cost failed. */
  public Sown plant(Request request) {
    PlayerRef p = request.player();
    int available = p.gameMode() == GameMode.CREATIVE
        ? request.maxCrops()
        : Math.max(0, request.seeds().read().amount() - request.reserve());
    int hoe = request.tills() ? CarriedTool.find(p, ItemKinds::isHoe, 0) : -1;
    int tillBudget = hoe < 0 ? 0 : p.gameMode() == GameMode.CREATIVE ? Integer.MAX_VALUE : durabilityLeft(p, hoe) - 1;
    List<BlockRef> targets = findPlantingTargets(p, request.origin(), request.seedType(), request.radius(),
        Math.min(request.maxCrops(), available), tillBudget);
    if (targets.isEmpty()) {
      return Sown.NONE;
    }
    boolean tills = tillBudget > 0;
    int tilled = tilling(targets);
    int paying = 0;
    for (BlockRef crop : targets) {
      if (XpProvenance.breakXpMultiplier(owner.getSkill(), crop) > 0D) {
        paying++;
      }
    }

    if (p.gameMode() == GameMode.CREATIVE) {
      int planted = plantTargets(p, targets, request.cropType(), tills);
      List<BlockRef> sown = targets.subList(0, planted);
      recordPlacements(sown);
      emitPlantingFx(p, sown);
      return new Sown(planted, Math.min(planted, paying));
    }

    int requested = targets.size();
    AbilityCharge charge = owner.payItemCostDeferred(
        p,
        "seeds",
        AdaptApi.platform().host().items().create(request.seedType()),
        requested,
        () -> hasSeeds(request.seeds(), request.seedType(), requested)
    );
    if (!charge.allowed()) {
      return Sown.NONE;
    }

    int planted = plantTargets(p, targets, request.cropType(), tills);
    if (planted != requested) {
      rollbackPlanting(targets, planted, request.cropType());
      owner.refundCost(charge.activationId(), AbilityRefundReason.ACTIVATION_FAILED);
      return Sown.NONE;
    }

    boolean defaultConsumed = !charge.defaultCostSuppressed()
        && consumeSeeds(request.seeds(), request.seedType(), planted);
    if (!charge.defaultCostSuppressed() && !defaultConsumed) {
      rollbackPlanting(targets, planted, request.cropType());
      owner.refundCost(charge.activationId(), AbilityRefundReason.ACTIVATION_FAILED);
      return Sown.NONE;
    }

    boolean settled = owner.settleCost(charge.activationId());
    if (!acceptsPlantingSettlement(defaultConsumed, charge.defaultCostSuppressed(), settled)) {
      rollbackPlanting(targets, planted, request.cropType());
      owner.refundCost(charge.activationId(), AbilityRefundReason.ACTIVATION_FAILED);
      return Sown.NONE;
    }

    if (tilled > 0) {
      CarriedTool.wear(p, hoe, tilled);
    }
    if (!scatter(p, targets, request.seedType(), request.cropType())) {
      recordPlacements(targets);
      emitPlantingFx(p, targets);
    }
    return new Sown(planted, paying);
  }

  /** Sown crops count as placed, as hand-planted ones do, so seedlings washed or punched away cannot pay again. */
  private static void recordPlacements(List<BlockRef> crops) {
    for (BlockRef crop : crops) {
      XpProvenance.recordPlacement(crop, null);
    }
  }

  /**
   * Seeds leave the hand as sprites and each crop is set as its seed lands; a cell taken in the meantime gets its seed
   * back as a drop. False, with the crops left in place, where sprites are not drawn.
   */
  private boolean scatter(PlayerRef p, List<BlockRef> targets, Id seedType, Id cropType) {
    if (!ExcavationFidelity.flies()) {
      return false;
    }
    Loc hand = p.eyeLocation().add(0D, -0.3D, 0D);
    ItemRef seed = AdaptApi.platform().host().items().create(seedType);
    int index = 0;
    for (BlockRef crop : targets) {
      if (!crop.type().equals(cropType)) {
        continue;
      }
      crop.setType(HerbalismSeedSower.AIR, false);
      Loc cell = crop.center();
      ExcavationFidelity.flyTo(seed, hand, cell, null);
      long landing = SEED_FLIGHT_TICKS + (index++ / 2L);
      if (!AdaptApi.scheduler().runAt(cell, () -> land(p, crop, seed, cropType), landing)) {
        land(p, crop, seed, cropType);
      }
    }
    return true;
  }

  private void land(PlayerRef p, BlockRef crop, ItemRef seed, Id cropType) {
    if (crop.isAir()) {
      crop.setType(cropType, true);
      XpProvenance.recordPlacement(crop, null);
      HerbalismSeedSower.plantFx(owner, p, crop);
    } else {
      crop.world().dropItemNaturally(crop.center().position(), seed.copy());
    }
  }

  /** Durability the carried tool in {@code slot} has left. */
  private static int durabilityLeft(PlayerRef p, int slot) {
    ItemRef tool = slot == CarriedTool.OFF_HAND ? p.inventory().offHand() : p.inventory().item(slot);
    return tool.maxDamage() - tool.damage();
  }

  /** Targets whose ground is bare dirt or grass, so planting there tills it. */
  private static int tilling(List<BlockRef> targets) {
    int count = 0;
    for (BlockRef crop : targets) {
      count += TILLABLE.contains(crop.relative(0, -1, 0).type()) ? 1 : 0;
    }
    return count;
  }

  private List<BlockRef> findPlantingTargets(PlayerRef p, BlockRef origin, Id seedType, int radius, int limit,
                                             int tillBudget) {
    List<BlockRef> targets = new ArrayList<>(Math.max(0, limit));
    int tilling = 0;
    WorldRef world = origin.world();
    int y = origin.y();

    for (int x = -radius; x <= radius && targets.size() < limit; x++) {
      for (int z = -radius; z <= radius && targets.size() < limit; z++) {
        int blockX = origin.x() + x;
        int blockZ = origin.z() + z;
        Loc baseLocation = new Loc(world, blockX, y, blockZ, 0F, 0F);
        if (!ownsPlantingTarget(p, baseLocation)) {
          continue;
        }

        BlockRef base = world.blockAt(blockX, y, blockZ);
        boolean tills = tilling < tillBudget;
        if (!isValidBase(seedType, base.type(), tills)) {
          continue;
        }
        if (!isValidBase(seedType, base.type(), false)
            && (!owner.canBlockPlace(p, baseLocation) || !ProtectionProbes.attemptBlockPlaceProbe(p, base))) {
          continue;
        }

        Loc cropLocation = new Loc(world, blockX, y + 1, blockZ, 0F, 0F);
        if (!ownsPlantingTarget(p, cropLocation)) {
          continue;
        }

        BlockRef crop = world.blockAt(blockX, y + 1, blockZ);
        if (!crop.isAir()
            || !owner.canBlockPlace(p, cropLocation)
            || !ProtectionProbes.attemptBlockPlaceProbe(p, crop)) {
          continue;
        }
        if (!ownsPlantingTarget(p, cropLocation)
            || !crop.isAir()
            || !isValidBase(seedType, base.type(), tills)) {
          continue;
        }

        targets.add(crop);
        if (!isValidBase(seedType, base.type(), false)) {
          tilling++;
        }
      }
    }

    return targets;
  }

  private int plantTargets(PlayerRef player, List<BlockRef> targets, Id cropType, boolean tills) {
    int planted = 0;
    for (BlockRef crop : targets) {
      if (!ownsPlantingTarget(player, crop.location()) || !crop.isAir()) {
        break;
      }
      BlockRef base = crop.relative(0, -1, 0);
      if (tills && TILLABLE.contains(base.type())) {
        base.setType(HerbalismSeedSower.FARMLAND, true);
      }
      crop.setType(cropType, true);
      planted++;
    }
    return planted;
  }

  private static boolean hasSeeds(SeedStack seeds, Id seedType, int amount) {
    ItemRef stack = seeds.read();
    return stack.type().equals(seedType) && stack.amount() >= amount;
  }

  private static boolean consumeSeeds(SeedStack seeds, Id seedType, int amount) {
    if (!hasSeeds(seeds, seedType, amount)) {
      return false;
    }

    ItemRef stack = seeds.read();
    int remaining = stack.amount() - amount;
    if (remaining <= 0) {
      seeds.write(AdaptApi.platform().host().items().empty());
    } else {
      stack.setAmount(remaining);
      seeds.write(stack);
    }
    return true;
  }

  private static void rollbackPlanting(List<BlockRef> targets, int planted, Id cropType) {
    for (int index = 0; index < planted; index++) {
      BlockRef crop = targets.get(index);
      if ((!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(crop.location()))
          && crop.type().equals(cropType)) {
        crop.setType(HerbalismSeedSower.AIR, true);
      }
    }
  }

  private void emitPlantingFx(PlayerRef p, List<BlockRef> targets) {
    int count = Math.min(12, targets.size());
    for (int index = 0; index < count; index++) {
      HerbalismSeedSower.plantFx(owner, p, targets.get(index));
    }
  }

  static boolean isValidBase(Id seedType, Id base, boolean tills) {
    if (seedType.equals(HerbalismSeedSower.NETHER_WART)) {
      return base.equals(HerbalismSeedSower.SOUL_SAND);
    }

    return base.equals(HerbalismSeedSower.FARMLAND) || (tills && TILLABLE.contains(base));
  }
}
