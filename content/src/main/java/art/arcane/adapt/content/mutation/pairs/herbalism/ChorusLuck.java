package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Herbalism leading Rift, third ability: Herbalist's Luck works on chorus plants, which can drop an ender pearl. */
public final class ChorusLuck extends PairAbility<ChorusLuck.Config> {
  private static final Set<Id> CHORUS = Set.of(Id.minecraft("chorus_plant"), Id.minecraft("chorus_flower"));
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  public ChorusLuck(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(HerbalismLuck.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || getActiveLevel(player) <= 0 || !CHORUS.contains(e.brokenState().type())) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    PlayerRef player = use.player();
    if (e == null || HerbalismParts.level(HerbalismLuck.ID, player) <= 0
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    e.block().world().dropItem(e.block().center().position(), AdaptApi.platform().host().items().create(ENDER_PEARL, 1));
    HerbalismLuck.luckySparkle(this, player, e.block().location(), Id.adapt("pollen"), new Rgb(170, 90, 220),
        Id.minecraft("block.chorus_flower.grow"));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Herbalist's Luck works on chorus plants: breaking one can drop an ender pearl.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a broken chorus plant drops an ender pearl at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values drop pearls more often.")
    double[] chanceByLevel = {0.02D, 0.04D, 0.06D};
  }
}
