package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Seaborne, first ability: while you are wet, a second pulse of Growth Aura reaches past the aura's
 * edge, and at the top level grows one more stage inside it. From level 2, crops your Harvest Moon sweep replants while
 * wet come back one stage grown.
 */
public final class MonsoonFields extends PairAbility<MonsoonFields.Config> {
  private static final int FOOD_FLOOR = 10;

  public MonsoonFields(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("water_bucket"));
    requires(HarvestMoon.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 2) + "x", 1);
    statLore(v, byLevel(getConfig().replantStagesByLevel, level), 2);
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
        withPlayerThread(player, () -> pulse(player, learner));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || byLevel(getConfig().replantStagesByLevel, level) <= 0 || !HerbalismParts.wet(player)) {
      return;
    }
    BlockRef crop = HerbalismParts.replantTarget(e);
    if (crop == null) {
      return;
    }
    List<BlockRef> field = HerbalismG1Parts.matureAround(crop,
        Math.min(getConfig().maxSweepRadius, (int) Math.ceil(HerbalismParts.sweepRadius(player))));
    fire(player, null, crop.location(), Mutations.farmedHarvest(crop), new Sweep(field));
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    Sweep sweep = context(Sweep.class);
    if (at == null || sweep == null || sweep.field().isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int stages = byLevel(getConfig().replantStagesByLevel, use.level());
    List<Planted> planted = new ArrayList<>(sweep.field().size());
    for (BlockRef crop : sweep.field()) {
      planted.add(new Planted(crop, crop.type()));
    }
    AdaptApi.scheduler().runAt(at, () -> {
      for (Planted crop : planted) {
        if (crop.block().type().equals(crop.type()) && crop.block().state().age() == 0) {
          HerbalismParts.tick(this, player, crop.block(), stages);
        }
      }
    }, 1L);
    return Outcome.INSTANT;
  }

  private void pulse(PlayerRef player, PlayerProfile learner) {
    int level = getActiveLevel(player);
    HerbalismGrowthAura aura = PairAbility.owned(HerbalismGrowthAura.ID, HerbalismGrowthAura.class);
    if (level <= 0 || !usable() || aura == null || !aura.isEnabled() || !HerbalismParts.wet(player)) {
      return;
    }
    int auraLevel = HerbalismParts.level(HerbalismGrowthAura.ID, player);
    if (auraLevel <= 0) {
      return;
    }
    double inner = aura.getRadius(aura.getLevelPercent(auraLevel));
    double reach = inner * byLevel(getConfig().reachByLevel, level);
    boolean deeper = level >= getConfig().innerStageLevel;
    Loc center = player.location();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (int sample = 0; sample < getConfig().samples; sample++) {
      double distance = random.nextDouble(Math.max(0.5D, reach));
      if (distance <= inner && !deeper) {
        continue;
      }
      double angle = random.nextDouble(Math.PI * 2D);
      BlockRef spot = center.world().blockAt(center.add(Math.sin(angle) * distance, 0D, Math.cos(angle) * distance));
      for (int dy = -1; dy <= 1; dy++) {
        BlockRef crop = spot.relative(0, dy, 0);
        BlockStateRef state = crop.state();
        if (!HerbalismGrowables.isCrop(crop.type()) || state.age() < 0 || state.age() >= state.maxAge()) {
          continue;
        }
        if (learner.consumeFood(getConfig().foodPerStage, FOOD_FLOOR)) {
          HerbalismParts.tick(this, player, crop, 1);
        }
        break;
      }
    }
  }

  private record Planted(BlockRef block, Id type) {
  }

  private record Sweep(List<BlockRef> field) {
  }

  @ConfigDescription("While wet, Growth Aura reaches farther and replanted crops come back a stage grown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth Aura reach while wet at levels 1, 2 and 3, as a multiple of its own radius.", impact = "Higher values grow crops farther out.")
    double[] reachByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Stages a crop replanted while wet comes back with at levels 1, 2 and 3.", impact = "Higher values ripen replanted fields sooner; 0 turns it off.")
    int[] replantStagesByLevel = {0, 1, 1};
    @ConfigDoc(value = "Level from which the wet pulse also grows crops inside the aura's own radius.", impact = "Lower values give the extra stage sooner.")
    int innerStageLevel = 3;
    @ConfigDoc(value = "Spots one wet pulse samples, once a second.", impact = "Higher values grow more per second.")
    int samples = 12;
    @ConfigDoc(value = "Farthest a wet sweep is checked for replanted crops, in blocks.", impact = "Lower values bound the work per sweep.")
    int maxSweepRadius = 12;
    @ConfigDoc(value = "Food each stage grown costs.", impact = "Higher values make the wet pulse hungrier.")
    double foodPerStage = 0.1D;
  }
}
