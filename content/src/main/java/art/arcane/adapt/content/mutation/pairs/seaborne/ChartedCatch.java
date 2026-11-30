package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Discovery, first ability: some catches come up as a sea chart to an unvisited structure. */
public final class ChartedCatch extends PairAbility<ChartedCatch.Config> {
  public ChartedCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || getActiveLevel(player) <= 0
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, getActiveLevel(player))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<String> types = getConfig().structures;
    if (types.isEmpty()) {
      return Outcome.MISSED;
    }
    Id structure = Id.tryParse(types.get(ThreadLocalRandom.current().nextInt(types.size())));
    Loc found = structure == null ? null
        : player.world().locateNearestStructure(player.location(), structure, getConfig().searchChunks, true);
    if (found == null) {
      return Outcome.MISSED;
    }
    ItemRef chart = SeaborneKit.item(Id.minecraft("paper"), 1);
    chart.setDisplayName(Text.key(PairMessages.signatureKey(getSlot()) + ".chart").resolve(player));
    chart.setLore(List.of(Format.capitalizeWords(structure.path().replace('_', ' ')) + ": " + found.blockX() + ", "
        + found.blockZ()));
    chart.setGlintOverride(true);
    SeaborneKit.giveCatch(player, chart);
    fx(player.location().add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.GLOW, 6, 0D, 0D, 0D, 0.3D, 0D)
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 1.1F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Some catches come up as a sea chart naming the nearest structure you have not visited yet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a catch brings up a chart at levels 1, 2 and 3.", impact = "Higher values give charts more often.")
    double[] chanceByLevel = {0.1D, 0.14D, 0.2D};
    @ConfigDoc(value = "Structure types a chart can lead to, one picked at random.", impact = "Add or remove structures to change where charts point.")
    List<String> structures = List.of("minecraft:shipwreck", "minecraft:ocean_ruin_cold", "minecraft:ocean_ruin_warm",
        "minecraft:buried_treasure", "minecraft:monument");
    @ConfigDoc(value = "How far a chart searches, in chunks.", impact = "Higher values find farther structures but search longer.")
    int searchChunks = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 60_000L, 60_000L};
    }
  }
}
