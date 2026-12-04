package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Sounds;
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

/** Herbalism leading Enchanting, third ability: Herbalist's Luck on flowers can drop lapis lazuli. */
public final class BluePetals extends PairAbility<BluePetals.Config> {
  private static final Id CORNFLOWER = Id.minecraft("cornflower");
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");
  private static final Set<Id> FLOWERS = Set.of(Id.minecraft("dandelion"), Id.minecraft("poppy"),
      Id.minecraft("blue_orchid"), Id.minecraft("allium"), Id.minecraft("azure_bluet"), Id.minecraft("red_tulip"),
      Id.minecraft("orange_tulip"), Id.minecraft("white_tulip"), Id.minecraft("pink_tulip"), Id.minecraft("oxeye_daisy"),
      CORNFLOWER, Id.minecraft("lily_of_the_valley"), Id.minecraft("lilac"), Id.minecraft("rose_bush"),
      Id.minecraft("peony"), Id.minecraft("wither_rose"));

  public BluePetals(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cornflower"));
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
    if (player == null || getActiveLevel(player) <= 0 || !FLOWERS.contains(e.brokenState().type())) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    PlayerRef player = use.player();
    if (e == null || HerbalismParts.level(HerbalismLuck.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    double chance = byLevel(getConfig().chanceByLevel, use.level());
    if (CORNFLOWER.equals(e.brokenState().type())) {
      chance *= getConfig().cornflowerFactor;
    }
    if (ThreadLocalRandom.current().nextDouble() >= chance) {
      return Outcome.MISSED;
    }
    e.block().world().dropItem(e.block().center().position(), AdaptApi.platform().host().items().create(LAPIS, 1));
    HerbalismLuck.luckySparkle(this, player, e.block().location(), HerbalismLuck.CLOVER, new Rgb(70, 110, 230),
        Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Herbalist's Luck on flowers can drop lapis lazuli; cornflowers more often.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a broken flower drops lapis lazuli at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values drop lapis more often.")
    double[] chanceByLevel = {0.01D, 0.02D, 0.03D};
    @ConfigDoc(value = "How many times as likely a cornflower drops lapis.", impact = "Higher values favour cornflowers more.")
    double cornflowerFactor = 2D;
  }
}
