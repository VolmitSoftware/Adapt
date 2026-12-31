package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Excavation leading Discovery, second ability: digging soft ground can turn up skulls, bone blocks and pottery
 * sherds. Relic Appraiser reads no record of who dug an item up, so the find itself is the reward.
 */
public final class FossilFind extends PairAbility<FossilFind.Config> {
  public FossilFind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    int level = getActiveLevel(e.player());
    if (level > 0 && Finds.rolls(e, byLevel(getConfig().chanceByLevel, level), "sand", "red_sand", "gravel", "mud",
        "clay", "dirt", "grass_block", "coarse_dirt", "rooted_dirt", "podzol", "mycelium")) {
      fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    if (at == null || getConfig().fossils.isEmpty()) {
      return Outcome.MISSED;
    }
    Finds.drop(this, use.player(), at, Finds.pick(getConfig().fossils), 1, true);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Soft ground digs can turn up skulls, bone blocks and pottery sherds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a soft-ground dig turns up a fossil at levels 1, 2 and 3.", impact = "Higher values find more fossils.")
    double[] chanceByLevel = {0.04D, 0.08D, 0.12D};
    @ConfigDoc(value = "Fossils a find can be.", impact = "Changes what turns up.")
    List<String> fossils = new ArrayList<>(List.of("skeleton_skull", "bone_block", "skull_pottery_sherd",
        "archer_pottery_sherd", "prize_pottery_sherd", "danger_pottery_sherd"));
  }
}
