package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.concurrent.ThreadLocalRandom;

/** Kinetics leading Discovery, second ability: in Pocket form you brush faster and Archaeologist can roll twice. */
public final class PocketBrushing extends PairAbility<PocketBrushing.Config> {
  private static final Id SUSPICIOUS_SAND = Id.minecraft("suspicious_sand");
  private static final Id SUSPICIOUS_GRAVEL = Id.minecraft("suspicious_gravel");
  private static final String DUSTED = "dusted";
  private static final int MAX_DUSTED = 3;

  public PocketBrushing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("decorated_pot"));
    requires(DiscoveryArchaeologist.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().secondRollByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBrushEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) <= 0 || !KineticsKit.pocket(p) || !suspicious(e.block().type())) {
      return;
    }
    int level = getActiveLevel(p);
    BlockStateRef next = e.newState();
    if (next != null && !suspicious(next.type())) {
      if (KineticsKit.learned(DiscoveryArchaeologist.ID, p) > 0
          && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().secondRollByLevel, level)) {
        fire(p, null, e.block().center(), Mutations.farmed(e.block()), Boolean.TRUE);
      }
      return;
    }
    if (next != null && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().fasterByLevel, level)) {
      BlockRef block = e.block();
      AdaptApi.scheduler().runAt(block.location(), () -> dust(block), 1L);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    DiscoveryArchaeologist archaeologist = PairAbility.owned(DiscoveryArchaeologist.ID, DiscoveryArchaeologist.class);
    if (context(Boolean.class) == null || archaeologist == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    ItemRef reward = DiscoveryArchaeologist.rollReward(false);
    Loc at = use.at();
    if (at != null && FlyInPort.current().available() && FlyInPort.current().fly(reward, at, p, FlyInSpec.SINGLE)) {
      AdaptApi.scheduler().runEntity(p, () -> give(p, reward), FlyInSpec.SINGLE.travelTicks());
      return Outcome.INSTANT;
    }
    give(p, reward);
    return Outcome.INSTANT;
  }

  private static void give(PlayerRef p, ItemRef reward) {
    if (!p.isOnline()) {
      return;
    }
    for (ItemRef left : p.inventory().addItem(reward.copy())) {
      p.world().dropItemNaturally(p.location().position(), left);
    }
  }

  private static void dust(BlockRef block) {
    BlockStateRef state = block.state();
    if (!suspicious(state.type())) {
      return;
    }
    String dusted = state.property(DUSTED);
    int stage = dusted == null ? 0 : parse(dusted);
    if (stage < MAX_DUSTED) {
      block.setState(state.with(DUSTED, Integer.toString(stage + 1)), false);
    }
  }

  private static int parse(String value) {
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException ignored) {
      return MAX_DUSTED;
    }
  }

  private static boolean suspicious(Id type) {
    return SUSPICIOUS_SAND.equals(type) || SUSPICIOUS_GRAVEL.equals(type);
  }

  @ConfigDescription("In Mass Shift's Pocket form you brush suspicious blocks faster and Archaeologist can roll twice.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance each brush stroke counts double at levels 1, 2 and 3.", impact = "Higher values finish brushing sooner.")
    double[] fasterByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Chance of a second Archaeologist roll when a block is done at levels 1, 2 and 3.", impact = "Higher values give more loot per dig.")
    double[] secondRollByLevel = {0.2D, 0.35D, 0.5D};
  }
}
