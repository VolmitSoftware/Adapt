package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Golemancy leading Pickaxe, first ability: a Breaker golem with a pickaxe in its home chest vein-mines the ore
 * connected to each block it breaks. From level 2 it smelts iron, gold and copper as it goes, and at level 3 its
 * pickaxe never drops below 1 durability.
 */
public final class MinersCore extends PairAbility<MinersCore.Config> {
  private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

  public MinersCore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().veinByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (GolemWork.BREAK.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.BREAKER) && getActiveLevel(e.owner()) > 0) {
      BlockRef center = GolemWork.target(e.golem(), e.task());
      if (center != null) {
        fire(e.owner(), null, center.center(), false, e.golem());
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    InventoryRef chest = golem == null ? null : Golems.homeChest(golem);
    WorldRef world = golem == null ? null : golem.entity().world();
    int slot = chest == null ? -1 : pickaxeSlot(chest);
    if (slot < 0 || world == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    ItemRef pickaxe = chest.item(slot);
    boolean smelt = use.level() >= getConfig().smeltLevel;
    boolean floor = use.level() >= getConfig().durabilityFloorLevel;
    List<BlockRef> veinBlocks = vein(world, use.center().blockX(), use.center().blockY(), use.center().blockZ(), byLevel(getConfig().veinByLevel, use.level()));
    AtomicBoolean worn = new AtomicBoolean();
    if (GolemWork.breakWave(this, owner, veinBlocks, (BlockRef ore) -> {
      if (worn.get() || Mutations.farmed(ore)) {
        return List.of();
      }
      Id type = ore.type();
      List<ItemRef> drops = GolemWork.breakFor(this, owner, ore, pickaxe);
      if (!drops.isEmpty() && !wear(chest, slot, pickaxe, floor)) {
        worn.set(true);
      }
      Id ingot = smelt ? PickaxeAutosmelt.getIngotFor(type) : null;
      List<ItemRef> smelted = new ArrayList<>();
      for (ItemRef drop : drops) {
        smelted.add(ingot != null && drop.type().path().startsWith("raw_") ? AdaptApi.platform().host().items().create(ingot, drop.amount()) : drop);
      }
      return smelted;
    }, (List<ItemRef> haul) -> GolemWork.deliver(golem, haul))) {
      return Outcome.INSTANT;
    }
    List<ItemRef> haul = new ArrayList<>();
    int mined = 0;
    for (BlockRef ore : veinBlocks) {
      if (Mutations.farmed(ore)) {
        continue;
      }
      Id type = ore.type();
      List<ItemRef> drops = GolemWork.breakFor(this, owner, ore, pickaxe);
      if (drops.isEmpty()) {
        continue;
      }
      mined++;
      Id ingot = smelt ? PickaxeAutosmelt.getIngotFor(type) : null;
      for (ItemRef drop : drops) {
        haul.add(ingot != null && drop.type().path().startsWith("raw_") ? AdaptApi.platform().host().items().create(ingot, drop.amount()) : drop);
      }
      if (!wear(chest, slot, pickaxe, floor)) {
        break;
      }
    }
    if (mined == 0) {
      return Outcome.MISSED;
    }
    GolemWork.deliver(golem, haul);
    return Outcome.INSTANT;
  }

  /** The connected ore around the broken block, nearest first, at most {@code limit}. */
  private static List<BlockRef> vein(WorldRef world, int x, int y, int z, int limit) {
    List<BlockRef> vein = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockPos> open = new ArrayDeque<>();
    BlockPos start = new BlockPos(x, y, z);
    seen.add(start);
    open.add(start);
    while (!open.isEmpty() && vein.size() < limit && seen.size() < limit * 8) {
      BlockPos at = open.poll();
      for (int[] side : SIDES) {
        BlockPos next = new BlockPos(at.x() + side[0], at.y() + side[1], at.z() + side[2]);
        if (!seen.add(next)) {
          continue;
        }
        BlockRef block = world.blockAt(next);
        if (PickaxeVein.isOre(block.type())) {
          vein.add(block);
          open.add(next);
          if (vein.size() >= limit) {
            break;
          }
        }
      }
    }
    return vein;
  }

  private static int pickaxeSlot(InventoryRef chest) {
    List<ItemRef> contents = chest.contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (item != null && !item.isEmpty() && ItemKinds.isPickaxe(item)) {
        return slot;
      }
    }
    return -1;
  }

  /** Wears the pickaxe by one; false when it broke. At the floor it stops one short of breaking. */
  private static boolean wear(InventoryRef chest, int slot, ItemRef pickaxe, boolean floor) {
    int max = pickaxe.maxDamage();
    if (max <= 0) {
      return true;
    }
    int damage = pickaxe.damage() + 1;
    if (damage >= max) {
      if (!floor) {
        chest.clear(slot);
        return false;
      }
      damage = max - 1;
    }
    pickaxe.setDamage(damage);
    chest.setItem(slot, pickaxe);
    return true;
  }

  @ConfigDescription("Breaker golems with a pickaxe at home vein-mine connected ore, smelt it from level 2 and keep their pickaxe at level 3.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most connected ore blocks mined after each break at levels 1, 2 and 3.", impact = "Higher values clear bigger veins.")
    int[] veinByLevel = {8, 16, 24};
    @ConfigDoc(value = "Level from which iron, gold and copper come out smelted.", impact = "Lower values smelt sooner.")
    int smeltLevel = 2;
    @ConfigDoc(value = "Level from which the golem's pickaxe never drops below 1 durability.", impact = "Lower values protect pickaxes sooner.")
    int durabilityFloorLevel = 3;
  }
}
