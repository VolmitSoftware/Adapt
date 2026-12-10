package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismField;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Chronos, first ability: crops Harvest &amp; Replant or Compost Cascade replants come back a few
 * stages grown instead of from seed.
 */
public final class HeadStart extends PairAbility<HeadStart.Config> implements HarvestMoon.PickHook {
  private static final Id COMPOSTER = Id.minecraft("composter");

  public HeadStart(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stagesByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef composter = e.clickedBlock();
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hand() == Hand.MAIN_HAND && e.useBlock() != UseResult.DENY
        && composter != null && player.isSneaking()) {
      watchCascade(player, composter);
    }
  }

  private void watchCascade(PlayerRef player, BlockRef composter) {
    HerbalismCompostCascade cascade = PairAbility.owned(HerbalismCompostCascade.ID, HerbalismCompostCascade.class);
    if (getActiveLevel(player) <= 0 || !COMPOSTER.equals(composter.type()) || cascade == null || !cascade.isEnabled()
        || cascade.getActiveLevel(player) <= 0 || player.hasCooldown(COMPOSTER)) {
      return;
    }
    List<HerbalismG2Parts.Watched> crops = new ArrayList<>();
    HerbalismField.scan(composter.world(), composter.center(), cascade.getRadius(cascade.getActiveLevel(player)),
        getConfig().compostScanBudget, (BlockRef crop) -> {
          if (HerbalismHarvest.isMature(crop)) {
            crops.add(new HerbalismG2Parts.Watched(crop, crop.type()));
          }
        });
    watch(player, crops);
  }

  @Override
  public void picked(PlayerRef player, BlockRef target, boolean farmed, List<HarvestMoon.Pick> picks) {
    List<BlockRef> natural = HerbalismG2Parts.naturalReplants(picks);
    if (getActiveLevel(player) > 0 && !natural.isEmpty()) {
      fire(player, null, natural.get(0).center(), false, new Replanted(natural));
    }
  }

  private void watch(PlayerRef player, List<HerbalismG2Parts.Watched> crops) {
    if (crops.isEmpty()) {
      return;
    }
    List<HerbalismG2Parts.Watched> natural = new ArrayList<>(crops.size());
    for (HerbalismG2Parts.Watched crop : crops) {
      if (!Mutations.farmedHarvest(crop.block())) {
        natural.add(crop);
      }
    }
    HerbalismG2Parts.afterReplant(player, natural, HerbalismG2Parts.REPLANT_SETTLE_TICKS,
        (List<BlockRef> replanted) -> fire(player, null, replanted.get(0).center(), false, new Replanted(replanted)));
  }

  @Override
  public Outcome run(BlockUse use) {
    Replanted replanted = context(Replanted.class);
    if (replanted == null) {
      return Outcome.MISSED;
    }
    int stages = byLevel(getConfig().stagesByLevel, use.level());
    int grown = 0;
    for (BlockRef crop : replanted.crops()) {
      BlockStateRef state = crop.state();
      if (state.age() == 0 && state.maxAge() > 1) {
        grown += HerbalismParts.stepUp(this, use.player(), crop, Math.min(stages, state.maxAge() - 1), 0L, 2L, null);
      }
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private record Replanted(List<BlockRef> crops) {
  }

  @ConfigDescription("Crops Harvest & Replant or Compost Cascade replants come back a few stages grown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth stages a replanted crop starts at, at levels 1, 2 and 3; never its last stage.", impact = "Higher values ripen replanted fields sooner.")
    int[] stagesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most blocks looked at around a composter when it replants.", impact = "Lower values do less work per composter click on huge fields.")
    int compostScanBudget = 24576;
  }
}
