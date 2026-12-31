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
 * Excavation leading Herbalism, third ability: digging mud or clay can turn up sugar cane, kelp or a lily pad. The
 * chance is a share of Mudlark's bonus roll.
 */
public final class MudPlanter extends PairAbility<MudPlanter.Config> {
  public MudPlanter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar_cane"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    int level = getActiveLevel(e.player());
    if (level > 0 && Finds.rolls(e, getConfig().mudlarkChance * byLevel(getConfig().shareByLevel, level), "mud", "clay",
        "muddy_mangrove_roots")) {
      fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    if (at == null || getConfig().plants.isEmpty()) {
      return Outcome.MISSED;
    }
    Finds.drop(this, use.player(), at, Finds.pick(getConfig().plants), 1, false);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Mud and clay digs can turn up sugar cane, kelp or a lily pad.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Mudlark's bonus roll chance on a mud or clay dig.", impact = "Higher values find plants more often.")
    double mudlarkChance = 0.25D;
    @ConfigDoc(value = "Share of those rolls that turn up a plant at levels 1, 2 and 3.", impact = "Higher values find plants more often.")
    double[] shareByLevel = {0.4D, 0.6D, 0.9D};
    @ConfigDoc(value = "Plants a find can be.", impact = "Changes what turns up.")
    List<String> plants = new ArrayList<>(List.of("sugar_cane", "kelp", "lily_pad"));
  }
}
