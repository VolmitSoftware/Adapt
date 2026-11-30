package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemWorkStatus;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.FurnaceRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Chronos, first ability: your golems at work carry a small Accelerate aura. Crops, furnaces,
 * smokers and brewing stands near a working golem advance as if you stood there.
 */
public final class TickKeeper extends PairAbility<TickKeeper.Config> {
  public TickKeeper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().rateByLevel, level), 0), 2);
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
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    List<GolemHandle> workers = Golems.near(owner, getConfig().radius, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && h.workStatus() == GolemWorkStatus.WORKING);
    int radius = Math.max(1, (int) Math.round(byLevel(getConfig().radiusByLevel, use.level())));
    double rate = byLevel(getConfig().rateByLevel, use.level());
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (GolemHandle golem : workers.subList(0, Math.min(workers.size(), getConfig().maxGolems))) {
      Loc center = golem.entity().location();
      WorldRef world = center.world();
      if (world == null) {
        continue;
      }
      for (int sample = 0; sample < getConfig().samplesPerGolem; sample++) {
        Loc target = new Loc(world, center.blockX() + random.nextInt(-radius, radius + 1), center.blockY() + random.nextInt(-1, 2),
            center.blockZ() + random.nextInt(-radius, radius + 1));
        AdaptApi.scheduler().runAt(target, () -> advance(owner, target, rate));
      }
    }
    return Outcome.MISSED;
  }

  private void advance(PlayerRef owner, Loc target, double rate) {
    WorldRef world = target.world();
    if (world == null || !world.isChunkLoaded(target.blockX() >> 4, target.blockZ() >> 4)) {
      return;
    }
    BlockRef block = world.blockAt(target);
    Id type = block.type();
    if (ChronosAccelerate.FURNACE_TYPES.contains(type)) {
      FurnaceRef furnace = block.furnace().orElse(null);
      if (furnace != null) {
        ChronosAura.advanceFurnace(this, owner, block, furnace, (int) Math.round(furnace.cookTimeTotal() * getConfig().cookBoost * rate));
      }
    } else if (ChronosAccelerate.BREWING_STAND.equals(type)) {
      BrewingStandRef stand = block.brewingStand().orElse(null);
      if (stand != null) {
        ChronosAura.advanceBrewingStand(this, owner, block, stand, (int) Math.round(400D * getConfig().cookBoost * rate));
      }
    } else if (ChronosAura.growable(block) && ThreadLocalRandom.current().nextDouble() < getConfig().growChance * rate) {
      GolemWork.grow(this, owner, block);
    }
  }

  @ConfigDescription("Your golems at work speed up crops, furnaces, smokers and brewing stands around them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a working golem its aura reaches at levels 1, 2 and 3.", impact = "Higher values speed up a wider area.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of the aura's full rate at levels 1, 2 and 3.", impact = "Higher values speed things up more.")
    double[] rateByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Chance at the full rate that a sampled crop grows a stage.", impact = "Higher values grow crops faster.")
    double growChance = 0.35D;
    @ConfigDoc(value = "Share of a furnace's cook time, or of a brew, skipped per sample at the full rate.", impact = "Higher values cook and brew faster.")
    double cookBoost = 0.1D;
    @ConfigDoc(value = "Blocks sampled around each working golem per second.", impact = "Higher values speed things up more but cost more.")
    int samplesPerGolem = 4;
    @ConfigDoc(value = "Most working golems that carry the aura at once.", impact = "Higher values speed up more workplaces at once.")
    int maxGolems = 8;
    @ConfigDoc(value = "Blocks from you within which working golems carry the aura.", impact = "Higher values reach golems farther away.")
    double radius = 64D;
  }
}
