package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Harvest & Replant's single-crop harvest: breaks a mature crop with the given tool, keeps one seed to replant it at
 * age 0, and drops or pockets the rest.
 */
public final class HerbalismHarvest {
  private static final double DROP_LIFT = 0.15D;
  private static final double DROP_ROLL = 0.18D;
  private static final double DROP_HOP = 0.08D;
  private final Adaptation<?> owner;
  private final PlayerPreference<HerbalismPreferences.Materials> materials;
  private final Predicate<BlockRef> paysXp;
  private final Listener listener;

  /** Runs on the crop's thread after each harvest. */
  public interface Listener {
    void harvested(PlayerRef player, boolean replanted);
  }

  /** {@code paysXp} decides, before the harvest, whether the crop pays the harvest and replant skill XP. */
  public HerbalismHarvest(Adaptation<?> owner, PlayerPreference<HerbalismPreferences.Materials> materials,
                          Predicate<BlockRef> paysXp, Listener listener) {
    this.owner = owner;
    this.materials = materials;
    this.paysXp = paysXp;
    this.listener = listener;
  }

  /** A hoe ready to harvest with: a copy of it, its cooldown material, and the hand it sits in. */
  public record Hoe(ItemRef tool, Id material, boolean offHand) {
  }

  /** The off-hand hoe if it is off cooldown, else the main-hand one, else null. */
  public static Hoe readyHoe(Adaptation<?> owner, PlayerRef p) {
    ItemRef right = p.inventory().mainHand();
    ItemRef left = p.inventory().offHand();
    if (ItemKinds.isTool(left) && ItemKinds.isHoe(left) && !p.hasCooldown(left.type())) {
      return new Hoe(left.copy(), left.type(), true);
    }
    if (ItemKinds.isTool(right) && ItemKinds.isHoe(right) && !p.hasCooldown(right.type())) {
      return new Hoe(right.copy(), right.type(), false);
    }
    return null;
  }

  /** A crop at its last growth stage; see {@link HerbalismGrowables#ageIsRipeness(Id)} for blocks that never count. */
  public static boolean isMature(BlockRef block) {
    Id type = block.type();
    return !type.isAir() && isMature(type, block.state());
  }

  /** {@link #isMature(BlockRef)} for a block of {@code type} in {@code state}. */
  public static boolean isMature(Id type, BlockStateRef state) {
    return HerbalismGrowables.ageIsRipeness(type) && state.age() >= 0 && state.age() == state.maxAge();
  }

  /** Harvests {@code b} when it is a mature crop the player may break; true when it did. */
  public boolean harvest(PlayerRef p, BlockRef b, ItemRef harvestTool) {
    return harvest(p, b, harvestTool, null);
  }

  /**
   * {@link #harvest(PlayerRef, BlockRef, ItemRef)} with the produce handed to {@code sink} instead of dropped or
   * pocketed; the seed kept for replanting is already taken out.
   */
  public boolean harvest(PlayerRef p, BlockRef b, ItemRef harvestTool,
                         @Nullable Consumer<List<ItemRef>> sink) {
    if (b == null || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(p))) {
      return false;
    }
    Id type = b.type();
    if (type.isAir() || !isMature(type, b.state()) || !owner.preference(p, materials).allows(type)
        || owner.getActiveBlockBreakLevel(p, b.location()) <= 0) {
      return false;
    }
    Harvest harvest = prepare(owner, p, b, harvestTool);
    if (harvest == null) {
      return false;
    }
    boolean paid = paysXp.test(b);
    boolean seedConsumed = harvest.replanted();
    List<ItemRef> items = harvest.items();
    double share = paid ? XpProvenance.harvestXpMultiplier(owner.getSkill(), b)
        * XpProvenance.fieldCycleMultiplier(owner.getSkill(), p, b) : 0D;
    if (!harvest.take(b, true)) {
      return false;
    }
    SkillHerbalism.Config skill = share > 0D ? herbalismConfig() : null;
    if (skill != null) {
      owner.xp(p, b.center(), skill.harvestPerAgeXP * harvest.state().age() * share);
      if (seedConsumed) {
        owner.xp(p, b.center(), skill.plantCropSeedsXP * share);
      }
    }
    stampGrower(p, items);
    if (sink != null) {
      sink.accept(items);
    } else {
      release(p, b, items);
    }

    listener.harvested(p, seedConsumed);

    HerbalismReplant.harvestFx(owner, p, b, harvest.state().type(), (ThreadLocalRandom.current().nextDouble() < (1D / (double) owner.getLevel(p))));
    return true;
  }

  /**
   * Herbalism's harvest rates: the owner's own skill, or the registered Herbalism skill for an owner on a mutated line,
   * whose config is the pair's.
   */
  private @Nullable SkillHerbalism.Config herbalismConfig() {
    if (owner.getSkill().getConfig() instanceof SkillHerbalism.Config own) {
      return own;
    }
    Skill<?> herbalism = AdaptApi.content().skill(SkillHerbalism.ID).orElse(null);
    return herbalism != null && herbalism.getConfig() instanceof SkillHerbalism.Config config ? config : null;
  }

  /** Where items carry components, marks harvested food with who grew it. */
  private static void stampGrower(PlayerRef p, List<ItemRef> items) {
    if (!Declarations.registered()) {
      return;
    }
    for (ItemRef item : items) {
      if (ItemKinds.isItem(item) && item.amount() > 0 && HerbalismHungryHippo.isFood(item.type())) {
        HerbalismDeclarations.HOMEGROWN.write(item, p.uuid());
      }
    }
  }

  private int siblingBlockBreakLevel(PlayerRef p, Id sibling, Loc location) {
    for (Adaptation<?> adaptation : owner.getSkill().getAdaptations()) {
      if (adaptation.getId().equals(sibling)) {
        return adaptation.getActiveBlockBreakLevel(p, location);
      }
    }
    return 0;
  }

  /** Hands {@code items} harvested at {@code b} to the player as a harvest would: pocketed with Drop to Inventory, else dropped. */
  public void release(PlayerRef p, BlockRef b, List<ItemRef> items) {
    if (items.isEmpty()) {
      return;
    }
    if (siblingBlockBreakLevel(p, Id.adapt("herbalism/drop_to_inventory"), b.location()) > 0) {
      pocket(p, b, items);
      return;
    }
    for (ItemRef i : items) {
      if (ItemKinds.isItem(i) && i.amount() > 0) {
        dropLow(p, b, i);
      }
    }
  }

  /** Drops {@code item} at the foot of crop {@code b} with a short roll toward the player, off the replanted seedling. */
  private static void dropLow(PlayerRef p, BlockRef b, ItemRef item) {
    Vec3 foot = b.location().position().add(0.5D, DROP_LIFT, 0.5D);
    Vec3 roll = p.location().position().subtract(foot).withY(0D).normalize().multiply(DROP_ROLL);
    p.world().dropItem(foot, item, (ItemEntityRef drop) -> drop.setVelocity(roll.withY(DROP_HOP)));
  }

  private void pocket(PlayerRef p, BlockRef b, List<ItemRef> items) {
    boolean caught = false;
    for (ItemRef i : items) {
      if (!ItemKinds.isItem(i) || i.amount() <= 0) {
        continue;
      }
      boolean allowedDrop = true;
      for (Adaptation<?> sibling : owner.getSkill().getAdaptations()) {
        if (sibling instanceof HerbalismDropToInventory pickup) {
          allowedDrop = pickup.acceptsDrop(p, i.type());
          break;
        }
      }
      if (!allowedDrop) {
        dropLow(p, b, i);
        continue;
      }
      ExcavationFidelity.flyIn(i, b.center(), p, null);
      List<ItemRef> overflow = p.inventory().addItem(i);
      if (overflow == null || overflow.isEmpty()) {
        caught = true;
      } else {
        for (ItemRef rest : overflow) {
          p.world().dropItem(p.location().position(), rest);
        }
      }
    }
    if (caught) {
      HerbalismReplant.pocketFx(owner, p);
    }
  }

  /** Take one mature crop, reserve the seed for its replacement and only then release the remaining produce. */
  public static @Nullable List<ItemRef> pick(Adaptation<?> owner, PlayerRef player, BlockRef block, ItemRef tool) {
    Harvest harvest = prepare(owner, player, block, tool);
    return harvest != null && harvest.take(block, false) ? harvest.items() : null;
  }

  private static @Nullable Harvest prepare(Adaptation<?> owner, PlayerRef player, BlockRef block, ItemRef tool) {
    BlockStateRef state = block.state();
    if (!isMature(state.type(), state) || !owner.canBlockBreak(player, block.location())
        || !ProtectionProbes.attemptBlockBreakProbe(player, block) || !state.type().equals(block.type()) || !isMature(block)) {
      return null;
    }
    List<ItemRef> items = new ArrayList<>(block.drops(tool, player));
    boolean replant = consumeSeed(items, state.placementItem());
    if (replant && (!owner.canBlockPlace(player, block.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, block))) {
      return null;
    }
    items.removeIf(item -> !ItemKinds.isItem(item) || item.amount() <= 0);
    return new Harvest(state, items, replant);
  }

  private record Harvest(BlockStateRef state, List<ItemRef> items, boolean replanted) {
    boolean take(BlockRef block, boolean physics) {
      if (!state.type().equals(block.type()) || !isMature(block)) {
        return false;
      }
      if (replanted) {
        block.setState(state.with("age", "0"), physics);
      } else {
        block.setType(HerbalismReplant.AIR, physics);
      }
      return !state.type().equals(block.type()) || !isMature(block);
    }
  }

  private static boolean consumeSeed(List<ItemRef> drops, Id seedType) {
    if (seedType == null || seedType.isAir()) {
      return false;
    }

    for (ItemRef drop : drops) {
      if (ItemKinds.isItem(drop) && drop.type().equals(seedType) && drop.amount() > 0) {
        drop.setAmount(drop.amount() - 1);
        return true;
      }
    }

    return false;
  }
}
