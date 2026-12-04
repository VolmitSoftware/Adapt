package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Pickaxe, first ability: underground, the growth pulse also ripens glow berries, spreads moss over
 * stone and lengthens dripstone around you, and from the top level grows amethyst buds.
 */
public final class CaveGarden extends PairAbility<CaveGarden.Config> {
  private static final Id MOSS = Id.minecraft("moss_block");
  private static final Id DRIPSTONE = Id.minecraft("pointed_dripstone");
  private static final Id BUDDING = Id.minecraft("budding_amethyst");
  private static final Id BUD = Id.minecraft("small_amethyst_bud");
  private static final Set<Id> VINES = Set.of(Id.minecraft("cave_vines"), Id.minecraft("cave_vines_plant"));
  private static final Set<Id> STONE = Set.of(Id.minecraft("stone"), Id.minecraft("deepslate"), Id.minecraft("tuff"));
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};

  public CaveGarden(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_berries"));
    requires(HerbalismGrowthAura.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerPulseByLevel, level), 1);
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

  private void pulse(PlayerRef player) {
    Loc at = player.location();
    if (getActiveLevel(player) <= 0 || HerbalismParts.level(HerbalismGrowthAura.ID, player) <= 0
        || player.world().highestBlockY(at.blockX(), at.blockZ()) <= at.blockY()) {
      return;
    }
    fire(player, null, at, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int most = byLevel(getConfig().blocksPerPulseByLevel, use.level());
    boolean amethyst = use.level() >= getConfig().amethystLevel;
    double radius = getConfig().radius;
    ThreadLocalRandom random = ThreadLocalRandom.current();
    BlockRef origin = player.world().blockAt(player.location());
    int grown = 0;
    for (int sample = 0; sample < getConfig().samplesPerPulse && grown < most; sample++) {
      BlockRef block = origin.relative((int) Math.round(random.nextDouble(-radius, radius)),
          random.nextInt(-3, 5), (int) Math.round(random.nextDouble(-radius, radius)));
      if (grow(player, block, amethyst)) {
        grown++;
        HerbalismFidelity.cue(this, block.center(), "cave_ripen", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx
                .particle(Particles.HAPPY_VILLAGER, 2, 0, 0.3D, 0, 0.3D, 0.01D));
      }
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean grow(PlayerRef player, BlockRef block, boolean amethyst) {
    Id type = block.type();
    if (HerbalismFidelity.realGrowth() && (VINES.contains(type) || DRIPSTONE.equals(type)
        || (amethyst && BUDDING.equals(type)))) {
      return HerbalismGrowthPulses.mayGrow(this, player, block) && HerbalismFidelity.grow(block, 1);
    }
    if (VINES.contains(type) && "false".equals(block.state().property("berries"))) {
      return change(player, block, () -> block.setState(block.state().with("berries", "true"), true));
    }
    if (STONE.contains(type) && block.relative(0, 1, 0).isAir() && nextTo(block, MOSS)) {
      return change(player, block, () -> {
        block.setType(MOSS, true);
        HerbalismSporeBloom.creep(this, player, block, MOSS);
      });
    }
    if (DRIPSTONE.equals(type) && "down".equals(block.state().property("vertical_direction"))) {
      BlockRef below = block.relative(0, -1, 0);
      return below.isAir() && change(player, below, () -> {
        below.setType(DRIPSTONE, false);
        below.setState(below.state().with("vertical_direction", "down"), false);
      });
    }
    if (amethyst && BUDDING.equals(type)) {
      for (BlockFace face : SIDES) {
        BlockRef side = block.relative(face);
        if (side.isAir()) {
          return change(player, side, () -> {
            side.setType(BUD, false);
            side.setState(side.state().with("facing", face.name().toLowerCase(Locale.ROOT)), false);
          });
        }
      }
    }
    return false;
  }

  private boolean change(PlayerRef player, BlockRef block, Runnable change) {
    if (!HerbalismGrowthPulses.mayGrow(this, player, block)) {
      return false;
    }
    change.run();
    XpProvenance.recordBonemeal(block);
    return true;
  }

  private static boolean nextTo(BlockRef block, Id type) {
    for (BlockFace face : SIDES) {
      if (type.equals(block.relative(face).type())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Underground, the growth pulse ripens glow berries, spreads moss, lengthens dripstone and grows amethyst buds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most cave blocks grown each pulse at levels 1, 2 and 3.", impact = "Higher values fill a cave faster.")
    int[] blocksPerPulseByLevel = {1, 2, 3};
    @ConfigDoc(value = "Level from which amethyst buds grow on budding amethyst.", impact = "Lower values unlock amethyst sooner.")
    int amethystLevel = 3;
    @ConfigDoc(value = "Reach of the pulse around you, in blocks.", impact = "Higher values cover more of the cave.")
    double radius = 8D;
    @ConfigDoc(value = "Spots looked at each pulse, every two seconds.", impact = "Higher values find growable blocks sooner, at a little more work.")
    int samplesPerPulse = 48;
  }
}
