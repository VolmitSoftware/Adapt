package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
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
  private static final int PULSE_TICKS = 20;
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
    ChronosAccelerate accelerate = owned(ChronosAccelerate.ID, ChronosAccelerate.class);
    if (accelerate == null || !accelerate.isEnabled()) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    List<GolemHandle> workers = Golems.near(owner, getConfig().radius, (GolemHandle h) -> h.state().mode() == GolemMode.WORK);
    int accelerateLevel = Mutations.level(accelerate, (Adaptation<?> held) -> held.getActiveLevel(owner));
    double rate = byLevel(getConfig().rateByLevel, use.level());
    double cookBoost = accelerate.getCookBoostFraction(accelerateLevel) * rate;
    double growChance = accelerate.getGrowChance(accelerateLevel) * rate;
    int radius = Math.max(1, (int) Math.round(byLevel(getConfig().radiusByLevel, use.level())));
    int advanced = 0;
    for (GolemHandle golem : workers.subList(0, Math.min(workers.size(), getConfig().maxGolems))) {
      advanced += sweep(owner, golem.entity().location(), radius, rate, cookBoost, growChance);
    }
    return advanced > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Advances every station and rolls every crop in the box around {@code center}; returns how many moved. */
  private int sweep(PlayerRef owner, Loc center, int radius, double rate, double cookBoost, double growChance) {
    WorldRef world = center.world();
    if (world == null) {
      return 0;
    }
    int advanced = 0;
    int visited = 0;
    for (int dy = -1; dy <= 1; dy++) {
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
          if (visited++ >= getConfig().maxBlocksPerGolem) {
            return advanced;
          }
          int x = center.blockX() + dx;
          int z = center.blockZ() + dz;
          if (world.isChunkLoaded(x >> 4, z >> 4) && AdaptApi.scheduler().owns(world, x >> 4, z >> 4)
              && advance(owner, world.blockAt(x, center.blockY() + dy, z), rate, cookBoost, growChance)) {
            advanced++;
          }
        }
      }
    }
    return advanced;
  }

  private boolean advance(PlayerRef owner, BlockRef block, double rate, double cookBoost, double growChance) {
    Id type = block.type();
    boolean furnace = ChronosAccelerate.FURNACE_TYPES.contains(type);
    boolean ticking = furnace || ChronosAccelerate.BREWING_STAND.equals(type) || ChronosAura.growable(block);
    if (ticking && TimePort.current().accelerate(block, 1D + rate * getConfig().tickFactorPerRate, PULSE_TICKS)) {
      return true;
    }
    boolean advanced;
    if (furnace) {
      FurnaceRef station = block.furnace().orElse(null);
      advanced = station != null
          && ChronosAura.advanceFurnace(this, owner, block, station, (int) Math.round(station.cookTimeTotal() * cookBoost));
    } else if (ChronosAccelerate.BREWING_STAND.equals(type)) {
      BrewingStandRef stand = block.brewingStand().orElse(null);
      advanced = stand != null && ChronosAura.advanceBrewingStand(this, owner, block, stand, (int) Math.round(400D * cookBoost));
    } else {
      if (!ChronosAura.growable(block) || ThreadLocalRandom.current().nextDouble() >= growChance
          || !GolemWork.grow(this, owner, block)) {
        return false;
      }
      ChronosAccelerate.cropFx(this, block.world(), block.x(), block.y(), block.z(), owner);
      return true;
    }
    if (advanced) {
      ChronosAccelerate.stationFx(this, block.world(), block.x(), block.y(), block.z(), furnace, owner);
    }
    return advanced;
  }

  @ConfigDescription("Your golems at work speed up crops, furnaces, smokers and brewing stands around them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra tick speed per point of rate where blocks can tick faster, so 2 at rate 1 runs a block three times as fast.", impact = "Higher values speed nearby blocks up more.")
    double tickFactorPerRate = 2D;
    @ConfigDoc(value = "Blocks around a working golem its aura reaches at levels 1, 2 and 3.", impact = "Higher values speed up a wider area.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of your Accelerate's rate the aura applies each second at levels 1, 2 and 3.", impact = "Higher values speed things up more.")
    double[] rateByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Most blocks visited around each working golem per second.", impact = "Lower values cap what a large farm costs; a level 3 aura spans 243 blocks.")
    int maxBlocksPerGolem = 256;
    @ConfigDoc(value = "Most working golems that carry the aura at once.", impact = "Higher values speed up more workplaces at once.")
    int maxGolems = 8;
    @ConfigDoc(value = "Blocks from you within which working golems carry the aura.", impact = "Higher values reach golems farther away.")
    double radius = 64D;
  }
}
