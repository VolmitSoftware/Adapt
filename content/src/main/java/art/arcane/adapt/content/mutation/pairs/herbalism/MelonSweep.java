package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Herbalism leading Axes, third ability: breaking a melon or pumpkin with an axe harvests every ripe one connected to
 * that patch into your inventory and leaves the stems.
 */
public final class MelonSweep extends PairAbility<MelonSweep.Config> {
  private static final Set<Id> FRUIT = Set.of(Id.minecraft("melon"), Id.minecraft("pumpkin"));
  private static final Set<Id> STEMS = Set.of(Id.minecraft("melon_stem"), Id.minecraft("pumpkin_stem"),
      Id.minecraft("attached_melon_stem"), Id.minecraft("attached_pumpkin_stem"));
  private static final int SEARCH_BUDGET = 512;

  public MelonSweep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("melon"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().fruitByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.protectionProbe() || !FRUIT.contains(block.type()) || getActiveLevel(player) <= 0
        || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, block.center(), Mutations.farmed(block), block);
  }

  /** The patch breaks outward along its connections and the slices fly to the inventory; false where waves are not drawn. */
  private boolean wave(PlayerRef player, BlockRef start, ItemRef axe, List<BlockRef> patch) {
    if (!ExcavationFidelity.waves() || patch.isEmpty()) {
      return false;
    }
    List<BlockRef> ordered = new ArrayList<>(patch);
    ordered.sort(Comparator.comparingDouble((BlockRef fruit) -> fruit.center().distanceSquared(start.center())));
    boolean started = ExcavationFidelity.breakWave(player, ordered, 1, 3, (BlockRef fruit) -> {
      if (Mutations.farmed(fruit) || !canBlockBreak(player, fruit.location())
          || !ProtectionProbes.attemptBlockBreakProbe(player, fruit) || fruit.isAir()) {
        return;
      }
      List<ItemRef> drops = fruit.drops(axe, player);
      Id kind = fruit.type();
      fruit.setType(Id.minecraft("air"), true);
      HerbalismFidelity.cue(this, fruit.center(), "melon_split", FxArgs.builder().id("block", kind).build(),
          FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
              .particle(Particles.HAPPY_VILLAGER, 3, 0, 0.3D, 0, 0.3D, 0.02D));
      for (ItemRef drop : drops) {
        ExcavationFinds.surface(player, fruit.center(), drop, null);
      }
    }, null);
    if (started) {
      fx(start.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_AXE_STRIP, 0.6F, 1.2F);
    }
    return started;
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef start = context(BlockRef.class);
    PlayerRef player = use.player();
    if (start == null) {
      return Outcome.MISSED;
    }
    ItemRef axe = player.inventory().mainHand();
    if (wave(player, start, axe, patch(start, byLevel(getConfig().fruitByLevel, use.level())))) {
      return Outcome.INSTANT;
    }
    int harvested = 0;
    for (BlockRef fruit : patch(start, byLevel(getConfig().fruitByLevel, use.level()))) {
      if (Mutations.farmed(fruit) || !canBlockBreak(player, fruit.location())
          || !ProtectionProbes.attemptBlockBreakProbe(player, fruit)) {
        continue;
      }
      List<ItemRef> drops = fruit.drops(axe, player);
      fruit.setType(Id.minecraft("air"), true);
      for (ItemRef drop : drops) {
        for (ItemRef rest : player.inventory().addItem(drop)) {
          player.world().dropItem(player.location().position(), rest);
        }
      }
      fx(fruit.center(), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
          .particle(Particles.HAPPY_VILLAGER, 3, 0, 0.3D, 0, 0.3D, 0.02D);
      harvested++;
    }
    if (harvested <= 0) {
      return Outcome.MISSED;
    }
    fx(start.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_AXE_STRIP, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  /** Up to {@code most} fruits linked to {@code start} through fruits and stems, nearest first. */
  private static List<BlockRef> patch(BlockRef start, int most) {
    List<BlockRef> fruits = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(start);
    seen.add(start.pos());
    while (!open.isEmpty() && fruits.size() < most && seen.size() < SEARCH_BUDGET) {
      BlockRef at = open.poll();
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            BlockRef next = at.relative(dx, dy, dz);
            if (!seen.add(next.pos())) {
              continue;
            }
            Id type = next.type();
            if (FRUIT.contains(type)) {
              fruits.add(next);
              open.add(next);
            } else if (STEMS.contains(type)) {
              open.add(next);
            }
          }
        }
      }
    }
    return fruits.size() > most ? fruits.subList(0, most) : fruits;
  }

  @ConfigDescription("Breaking a melon or pumpkin with an axe harvests the whole connected patch into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most fruits one break harvests at levels 1, 2 and 3.", impact = "Higher values clear bigger patches per swing.")
    int[] fruitByLevel = {8, 16, 24};
  }
}
