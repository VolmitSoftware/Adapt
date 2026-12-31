package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Excavation leading Kinetics, second ability: in Mass Shift's Titan form a shovel dig takes more of the cells around
 * it, and at level 3 one row deeper too. Titan form shows as a scale above normal, which is what is read here.
 */
public final class TitanDigger extends PairAbility<TitanDigger.Config> {
  public TitanDigger(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().cellsByLevel, level), 1);
    statLore(v, level >= getConfig().deeperLevel ? "1" : "0", 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && Digging.shovelDig(e) && titan(player)) {
      fire(player, null, e.block().location(), Mutations.farmed(e.block()), e.block());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    PlayerRef player = use.player();
    if (dug == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> cells = new ArrayList<>(Faces.around(player, dug)
        .subList(0, Math.min(8, byLevel(getConfig().cellsByLevel, use.level()))));
    if (use.level() >= getConfig().deeperLevel) {
      BlockRef behind = Faces.behind(player, dug);
      cells.add(behind);
      cells.addAll(Faces.around(player, behind));
    }
    if (Faces.wave(player, cells, cells.size(), (BlockRef cell) -> ExcavationBlocks.isShovelable(cell.type())
        && !Mutations.farmed(cell), getConfig().durabilityPerBlock)) {
      return Outcome.INSTANT;
    }
    int broken = 0;
    for (BlockRef cell : cells) {
      if (ExcavationBlocks.isShovelable(cell.type()) && !Mutations.farmed(cell)
          && BonusBreaks.breakBlock(player, cell, getConfig().durabilityPerBlock)) {
        broken++;
      }
    }
    return broken > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  static boolean titan(PlayerRef player) {
    return player.hasAttribute(Attributes.SCALE) && player.attributeValue(Attributes.SCALE) > 1.05D;
  }

  @ConfigDescription("In Titan form a shovel dig takes more of the face around it, and deeper at the top level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Cells around the dug block taken in Titan form at levels 1, 2 and 3.", impact = "Higher values clear more of the face.")
    int[] cellsByLevel = {5, 7, 8};
    @ConfigDoc(value = "Level from which the dig also takes the face one row deeper.", impact = "Lower values dig deeper sooner; above 3 turns it off.")
    int deeperLevel = 3;
    @ConfigDoc(value = "Shovel durability spent per extra block.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
  }
}
