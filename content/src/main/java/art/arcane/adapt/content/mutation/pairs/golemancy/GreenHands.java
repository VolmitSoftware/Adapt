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
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Herbalism, first ability: your Harvester golems carry part of your Growth Aura while they work,
 * and from level 2 spare seeds in their home chest are composted into bone meal.
 */
public final class GreenHands extends PairAbility<GreenHands.Config> {
  private static final int PULSE_TICKS = 40;
  private static final double GROWTH_FACTOR = 4D;
  private static final List<Id> SEEDS = List.of(Id.minecraft("wheat_seeds"), Id.minecraft("beetroot_seeds"),
      Id.minecraft("melon_seeds"), Id.minecraft("pumpkin_seeds"), Id.minecraft("torchflower_seeds"));
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");

  public GreenHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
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
    int aura = Golems.level(HerbalismGrowthAura.ID, owner);
    double chance = getConfig().growChancePerAuraLevel * aura * byLevel(getConfig().shareByLevel, use.level());
    boolean compost = use.level() >= getConfig().compostLevel;
    List<GolemHandle> harvesters = Golems.near(owner, getConfig().radius, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && Golems.runs(h, GolemCoreType.HARVESTER));
    boolean composted = false;
    for (GolemHandle golem : harvesters.subList(0, Math.min(harvesters.size(), getConfig().maxGolems))) {
      if (chance > 0D) {
        grow(owner, golem.entity().location(), chance);
      }
      if (compost) {
        InventoryRef chest = Golems.homeChest(golem);
        composted |= chest != null && compost(chest);
      }
    }
    return composted ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void grow(PlayerRef owner, Loc center, double chance) {
    WorldRef world = center.world();
    if (world == null) {
      return;
    }
    int radius = getConfig().auraRadius;
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (int sample = 0; sample < getConfig().samplesPerGolem; sample++) {
      Loc target = new Loc(world, center.blockX() + random.nextInt(-radius, radius + 1), center.blockY() + random.nextInt(-1, 2),
          center.blockZ() + random.nextInt(-radius, radius + 1));
      AdaptApi.scheduler().runAt(target, () -> {
        if (!world.isChunkLoaded(target.blockX() >> 4, target.blockZ() >> 4)) {
          return;
        }
        BlockRef block = world.blockAt(target);
        if (ChronosAura.growable(block) && TimePort.current().accelerate(block, 1D + chance * GROWTH_FACTOR, PULSE_TICKS)) {
          return;
        }
        if (ChronosAura.growable(block) && ThreadLocalRandom.current().nextDouble() < chance) {
          GolemWork.grow(this, owner, block);
        }
      });
    }
  }

  /** Turns a batch of seeds above the kept reserve into one bone meal. */
  private boolean compost(InventoryRef chest) {
    for (Id seed : SEEDS) {
      if (chest.contains(seed, getConfig().seedReserve + getConfig().seedsPerBoneMeal)) {
        chest.removeItem(seed, getConfig().seedsPerBoneMeal);
        chest.addItem(AdaptApi.platform().host().items().create(BONE_MEAL));
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Harvester golems carry part of your Growth Aura and compost spare seeds into bone meal.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Growth Aura a working Harvester carries at levels 1, 2 and 3.", impact = "Higher values grow crops faster.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Chance per Growth Aura level that a sampled crop grows a stage.", impact = "Higher values grow crops faster.")
    double growChancePerAuraLevel = 0.06D;
    @ConfigDoc(value = "Blocks around the Harvester the aura reaches.", impact = "Higher values cover more of the field.")
    int auraRadius = 4;
    @ConfigDoc(value = "Blocks sampled around each Harvester per pulse.", impact = "Higher values grow more but cost more.")
    int samplesPerGolem = 6;
    @ConfigDoc(value = "Level from which spare seeds are composted.", impact = "Lower values compost sooner.")
    int compostLevel = 2;
    @ConfigDoc(value = "Seeds of a kind always kept in the chest for replanting.", impact = "Higher values keep more seeds back.")
    int seedReserve = 64;
    @ConfigDoc(value = "Spare seeds turned into one bone meal.", impact = "Lower values make more bone meal.")
    int seedsPerBoneMeal = 8;
    @ConfigDoc(value = "Most Harvesters that carry the aura at once.", impact = "Higher values cover more fields at once.")
    int maxGolems = 8;
    @ConfigDoc(value = "Blocks from you within which Harvesters carry the aura.", impact = "Higher values reach farther fields.")
    double radius = 96D;
  }
}
