package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Architect, third ability: crops on dirt or farmland you placed yourself get an extra stage from
 * each growth pulse, so raised beds and rooftop gardens outgrow a field.
 */
public final class PlanterBoxes extends PairAbility<PlanterBoxes.Config> {
  private static final Set<Id> SOIL = Set.of(Id.minecraft("dirt"), Id.minecraft("coarse_dirt"), Id.minecraft("rooted_dirt"),
      Id.minecraft("farmland"), Id.minecraft("grass_block"), Id.minecraft("soul_sand"));
  private static final int TRACKED_PLACEMENTS = 256;
  private final PlayerPlacements placements = new PlayerPlacements("planter-placements", TRACKED_PLACEMENTS);

  public PlanterBoxes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flower_pot"));
    requires(Wildgrowth.ID);
    setInterval(850);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> pulse(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (SOIL.contains(e.block().type()) && getActiveLevel(e.player()) > 0) {
      placements.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placements.forget(e.player().uuid());
  }

  private void pulse(PlayerRef player) {
    Wildgrowth wildgrowth = PairAbility.owned(Wildgrowth.ID, Wildgrowth.class);
    int growthLevel = wildgrowth == null || !wildgrowth.isEnabled() ? 0 : wildgrowth.getActiveLevel(player);
    if (getActiveLevel(player) <= 0 || growthLevel <= 0) {
      return;
    }
    List<BlockRef> beds = placements.near(player, player.world(), player.location().blockPos(),
        wildgrowth.getRadius(growthLevel), (BlockRef soil) -> SOIL.contains(soil.type()) && growing(soil.relative(0, 1, 0)));
    if (!beds.isEmpty()) {
      fire(player, null, player.location(), false, new Beds(beds));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Beds beds = context(Beds.class);
    if (beds == null) {
      return Outcome.MISSED;
    }
    double chance = byLevel(getConfig().chanceByLevel, use.level());
    int grown = 0;
    for (BlockRef soil : beds.soil()) {
      if (grown < getConfig().maxCropsPerPulse && ThreadLocalRandom.current().nextDouble() < chance) {
        grown += HerbalismParts.stepUp(this, use.player(), soil.relative(0, 1, 0), 1, 0L, 1L, "sprout_puff");
      }
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean growing(BlockRef crop) {
    BlockStateRef state = crop.state();
    return state.age() >= 0 && state.age() < state.maxAge();
  }

  private record Beds(List<BlockRef> soil) {
  }

  @ConfigDescription("Crops on soil you placed yourself grow an extra stage each growth pulse while Wildgrowth is around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance each crop on your own soil grows an extra stage per pulse at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values ripen planter crops faster.")
    double[] chanceByLevel = {1D / 3D, 0.5D, 1D};
    @ConfigDoc(value = "Most crops one pulse grows an extra stage.", impact = "Lower values keep each pulse's work small.")
    int maxCropsPerPulse = 32;
  }
}
