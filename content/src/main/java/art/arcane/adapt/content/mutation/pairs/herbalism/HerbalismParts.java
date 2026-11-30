package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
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
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * What the abilities Herbalism leads share: the parents they build on and the ground and crops they read. A player
 * holding one of them has mutated Herbalism, so its originals that an upgrade stands in for read level 0 on their own:
 * Harvest Moon stands in for Harvest &amp; Replant, Compost Cascade and Herbalist's Luck, Wildgrowth for Growth Aura,
 * Bee Shepherd and Seed Sower, and Iron Stomach for Herbalist's Hippo and Hungry Shield. {@link #level} reads the level
 * the held upgrade lends.
 */
final class HerbalismParts {
  /** The natural ground Rooted Footing stands on. */
  static final Set<Id> SOIL = Set.of(Id.minecraft("farmland"), Id.minecraft("grass_block"), Id.minecraft("moss_block"),
      Id.minecraft("mycelium"), Id.minecraft("dirt"), Id.minecraft("rooted_dirt"));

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

  /** Whether either hand holds a flower. */
  static boolean holdsFlower(PlayerRef player) {
    return flower(player.inventory().mainHand()) || flower(player.inventory().offHand());
  }

  /**
   * Ages the crop up to {@code steps} stages where the player may, records it as grown by Adapt and plays the aura's
   * sparkle; the stages it grew.
   */
  static int grow(Adaptation<?> owner, PlayerRef player, BlockRef crop, int steps) {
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
