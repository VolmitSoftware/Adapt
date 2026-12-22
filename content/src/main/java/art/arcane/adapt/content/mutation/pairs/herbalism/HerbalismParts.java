package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * What the abilities Herbalism leads share: the parents they build on and the ground and crops they read. A player
 * holding one of them has mutated Herbalism, so its originals that an upgrade stands in for read level 0 on their own:
 * Harvest Moon stands in for Harvest &amp; Replant, Compost Cascade and Herbalist's Luck, Wildgrowth for Growth Aura,
 * Bee Shepherd and Seed Sower, and Iron Stomach for Herbalist's Hippo and Hungry Shield. {@link #level} reads the level
 * the held upgrade lends.
 */
public final class HerbalismParts {
  /** The natural ground Rooted Footing stands on. */
  static final Set<Id> SOIL = Set.of(Id.minecraft("farmland"), Id.minecraft("grass_block"), Id.minecraft("moss_block"),
      Id.minecraft("mycelium"), Id.minecraft("dirt"), Id.minecraft("rooted_dirt"));
  /** Plants besides flowers, crops and leaves. */
  private static final Set<Id> PLANTS = Set.of(Id.minecraft("short_grass"), Id.minecraft("tall_grass"),
      Id.minecraft("fern"), Id.minecraft("large_fern"), Id.minecraft("sweet_berry_bush"), Id.minecraft("azalea"),
      Id.minecraft("flowering_azalea"), Id.minecraft("moss_carpet"), Id.minecraft("vine"));
  /** Open ground bees can rise from while nothing covers it. */
  private static final Set<Id> TURF = Set.of(Id.minecraft("grass_block"), Id.minecraft("moss_block"));
  private static final int PLANT_BELOW = 2;
  private static final int PLANT_ABOVE = 1;

  private HerbalismParts() {
  }

  /** The registered, enabled adaptation {@code id}, or null. */
  static @Nullable Adaptation<?> parent(Id id) {
    Adaptation<?> adaptation = AdaptApi.isRunning() ? AdaptApi.content().adaptation(id).orElse(null) : null;
    return adaptation != null && adaptation.isEnabled() ? adaptation : null;
  }

  /**
   * The player's active level in the adaptation {@code id}, or the level a held upgrade that stands in for it lends; 0
   * when it is missing, disabled or neither is held.
   */
  static int level(Id id, PlayerRef player) {
    Adaptation<?> adaptation = parent(id);
    return adaptation == null ? 0 : Mutations.level(adaptation, (Adaptation<?> held) -> held.getActiveLevel(player));
  }

  /**
   * The mature crop this click is about to harvest with Harvest Moon, which stands in for Harvest &amp; Replant, or
   * null. Read it before Harvest Moon's own monitor handler runs, at a priority under {@code MONITOR}.
   */
  static @Nullable BlockRef replantTarget(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || e.useBlock() == UseResult.DENY) {
      return null;
    }
    BlockRef crop = e.clickedBlock();
    PlayerRef player = e.player();
    Adaptation<?> moon = parent(HarvestMoon.ID);
    if (crop == null || moon == null || moon.getActiveLevel(player) <= 0 || !HerbalismHarvest.isMature(crop)
        || HerbalismHarvest.readyHoe(moon, player) == null) {
      return null;
    }
    return crop;
  }

  /** How far the player's Harvest Moon sweep reaches, in blocks; 0 without Harvest Moon. */
  static double sweepRadius(PlayerRef player) {
    HarvestMoon moon = PairAbility.owned(HarvestMoon.ID, HarvestMoon.class);
    int level = moon == null || !moon.isEnabled() ? 0 : moon.getActiveLevel(player);
    return level <= 0 ? 0D : moon.getFieldRadius(level);
  }

  /** Whether the player stands in water or in rain. */
  static boolean wet(PlayerRef player) {
    Loc at = player.location();
    return player.isInWater() || player.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ());
  }

  /** Whether the player stands on {@link #SOIL}. */
  static boolean onSoil(PlayerRef player) {
    return SOIL.contains(player.world().blockAt(player.location().add(0D, -1D, 0D)).type());
  }

  /** Whether the item is a flower Bee Shepherd answers to. */
  static boolean flower(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && HerbalismBeeShepherd.isFlower(item.type());
  }

  /**
   * The plant nearest {@code feet} that bees can rise from and the player may use: an {@link #isPlant} block, or grass
   * or moss with air above, within {@code reach} blocks across and two blocks below
   * to one above. Null when there is none.
   */
  public static @Nullable BlockRef plantNear(Loc feet, double reach, PlayerRef player) {
    WorldRef world = feet.world();
    if (world == null || reach < 0D) {
      return null;
    }
    int span = (int) Math.floor(reach);
    BlockRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (int dx = -span; dx <= span; dx++) {
      for (int dz = -span; dz <= span; dz++) {
        if (dx * dx + dz * dz > reach * reach) {
          continue;
        }
        for (int dy = -PLANT_BELOW; dy <= PLANT_ABOVE; dy++) {
          BlockRef block = world.blockAt(feet.blockX() + dx, feet.blockY() + dy, feet.blockZ() + dz);
          double distance = dx * dx + dy * dy + dz * dz;
          if (distance < bestDistance && plant(block) && ProtectionProbes.attemptBlockUse(player, block)) {
            best = block;
            bestDistance = distance;
          }
        }
      }
    }
    return best;
  }

  private static boolean plant(BlockRef block) {
    Id type = block.type();
    return isPlant(type) || (TURF.contains(type) && block.relative(0, 1, 0).isAir());
  }

  /**
   * Whether the block is a plant: a flower, crop, grass, fern, berry bush, azalea, moss carpet, vine or leaves.
   * Nylium is left to the caller.
   */
  static boolean isPlant(Id type) {
    return HerbalismBeeShepherd.isFlower(type) || HerbalismGrowables.isCrop(type) || PLANTS.contains(type)
        || (type.isMinecraft() && type.path().endsWith("_leaves"));
  }

  /** Whether either hand holds a flower. */
  static boolean holdsFlower(PlayerRef player) {
    return flower(player.inventory().mainHand()) || flower(player.inventory().offHand());
  }

  /**
   * Ages the crop up to {@code steps} stages where the player may, records it as grown by Adapt and plays the aura's
   * sparkle; the stages it grew.
   */
  static int grow(Adaptation<?> owner, PlayerRef player, BlockRef crop, int steps) {
    return setAge(owner, player, crop, steps);
  }

  /**
   * As {@link #grow}, but where blocks take extra random ticks the crop grows by its own rules instead of having its
   * age written; the stages paid for.
   */
  static int tick(Adaptation<?> owner, PlayerRef player, BlockRef crop, int steps) {
    if (!HerbalismFidelity.realGrowth()) {
      return setAge(owner, player, crop, steps);
    }
    BlockStateRef state = crop.state();
    if (steps <= 0 || (state.age() >= 0 && state.age() >= state.maxAge())
        || !HerbalismGrowthPulses.mayGrow(owner, player, crop) || !HerbalismFidelity.grow(crop, steps)) {
      return 0;
    }
    XpProvenance.recordBonemeal(crop);
    HerbalismGrowthAura.growFx(owner, player, crop, false);
    return steps;
  }

  /**
   * Where blocks take extra ticks, raises the crop one stage every {@code everyTicks} starting after
   * {@code delayTicks}, so clients see it climb through each stage, ending with {@code puff} at the crop when set; else
   * as {@link #grow}. The stages it will grow.
   */
  static int stepUp(Adaptation<?> owner, PlayerRef player, BlockRef crop, int steps, long delayTicks, long everyTicks,
                    @Nullable String puff) {
    if (!HerbalismFidelity.realGrowth()) {
      return setAge(owner, player, crop, steps);
    }
    BlockStateRef state = crop.state();
    int stages = Math.min(steps, state.maxAge() - state.age());
    if (stages <= 0 || state.age() < 0 || !HerbalismGrowthPulses.mayGrow(owner, player, crop)) {
      return 0;
    }
    Id type = crop.type();
    for (int stage = 0; stage < stages; stage++) {
      boolean last = stage == stages - 1;
      Runnable step = () -> {
        if (crop.type().equals(type) && setAge(owner, player, crop, 1) > 0 && last && puff != null) {
          HerbalismFidelity.cue(owner, crop.center(), puff, FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC, player,
              (FxEmitter ignored) -> {
              });
        }
      };
      long at = delayTicks + (stage * Math.max(1L, everyTicks));
      if (at <= 0L) {
        step.run();
      } else if (!AdaptApi.scheduler().runAt(crop.location(), step, at)) {
        step.run();
      }
    }
    return stages;
  }

  /** Ticks a sown seed sprite takes to reach its cell. */
  static final long SEED_FLIGHT_TICKS = 8L;

  /**
   * Where sprites are drawn, flies one seed from the player's hand to {@code crop} and, as it lands, runs
   * {@code beforeLand} and sets the crop, or drops the seed back when the cell was taken; false, with nothing done,
   * elsewhere.
   */
  static boolean sowInFlight(Adaptation<?> owner, PlayerRef player, BlockRef crop, Id seedType, Id cropType,
                             long landing, @Nullable Runnable beforeLand) {
    if (!ExcavationFidelity.flies()) {
      return false;
    }
    ItemRef seed = AdaptApi.platform().host().items().create(seedType);
    ExcavationFidelity.flyTo(seed, player.eyeLocation().add(0D, -0.3D, 0D), crop.center(), null);
    Runnable land = () -> {
      if (!crop.isAir()) {
        crop.world().dropItemNaturally(crop.center().position(), seed.copy());
        return;
      }
      if (beforeLand != null) {
        beforeLand.run();
      }
      crop.setType(cropType, true);
      HerbalismSeedSower.plantFx(owner, player, crop);
    };
    if (!AdaptApi.scheduler().runAt(crop.location(), land, Math.max(1L, landing))) {
      land.run();
    }
    return true;
  }

  private static int setAge(Adaptation<?> owner, PlayerRef player, BlockRef crop, int steps) {
    BlockStateRef state = crop.state();
    if (steps <= 0 || state.age() < 0 || state.age() >= state.maxAge() || !HerbalismGrowthPulses.mayGrow(owner, player, crop)) {
      return 0;
    }
    int age = Math.min(state.maxAge(), state.age() + steps);
    crop.setState(state.with("age", Integer.toString(age)), true);
    XpProvenance.recordBonemeal(crop);
    HerbalismGrowthAura.growFx(owner, player, crop, age >= state.maxAge());
    return age - state.age();
  }
}
