package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Discovery, second ability: while Wildgrowth is around you, ripe crops, bee nests and wild berries
 * nearby glow for you, as Keen Eye outlines chests.
 */
public final class FieldSurvey extends PairAbility<FieldSurvey.Config> {
  private static final Set<Id> NESTS = Set.of(Id.minecraft("bee_nest"), Id.minecraft("beehive"));
  private static final Id BERRIES = Id.minecraft("sweet_berry_bush");
  private static final Rgb CROP = new Rgb(230, 190, 70);
  private static final Rgb NEST = new Rgb(250, 210, 60);
  private static final Rgb BERRY = new Rgb(200, 40, 60);
  private static final int HEIGHT = 4;

  public FieldSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
    requires(HerbalismGrowthAura.ID);
    setInterval(3000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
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
        withPlayerThread(player, () -> survey(player));
      }
    }
  }

  private void survey(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || HerbalismParts.level(HerbalismGrowthAura.ID, player) <= 0) {
      return;
    }
    List<BlockRef> found = new ArrayList<>();
    Set<Long> seen = new HashSet<>();
    double radius = byLevel(getConfig().radiusByLevel, level);
    Loc feet = player.location();
    WorldRef world = player.world();
    int chunkReach = (int) Math.ceil(radius / 16D);
    for (int cx = -chunkReach; cx <= chunkReach && found.size() < getConfig().maxOutlines; cx++) {
      for (int cz = -chunkReach; cz <= chunkReach && found.size() < getConfig().maxOutlines; cz++) {
        int chunkX = feet.chunkX() + cx;
        int chunkZ = feet.chunkZ() + cz;
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
          continue;
        }
        for (BlockRef block : world.blockEntities(chunkX, chunkZ)) {
          if (found.size() < getConfig().maxOutlines && NESTS.contains(block.type())
              && block.location().distanceSquared(feet) <= radius * radius && seen.add(key(block))) {
            found.add(block);
          }
        }
      }
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (int sample = 0; sample < getConfig().samplesPerPulse && found.size() < getConfig().maxOutlines; sample++) {
      double angle = random.nextDouble(Math.PI * 2D);
      double distance = random.nextDouble(Math.max(0.5D, radius));
      BlockRef column = world.blockAt(feet.add(Math.sin(angle) * distance, 0D, Math.cos(angle) * distance));
      for (int dy = -HEIGHT; dy <= HEIGHT; dy++) {
        BlockRef block = column.relative(0, dy, 0);
        if (HerbalismHarvest.isMature(block) && seen.add(key(block))) {
          found.add(block);
          break;
        }
      }
    }
    if (!found.isEmpty()) {
      fire(player, null, feet, false, new Survey(found));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Survey survey = context(Survey.class);
    if (survey == null) {
      return Outcome.MISSED;
    }
    for (BlockRef block : survey.found()) {
      Rgb color = NESTS.contains(block.type()) ? NEST : BERRIES.equals(block.type()) ? BERRY : CROP;
      if (!ExcavationFidelity.outline(getId().toString(), "survey-" + block.x() + ":" + block.y() + ":" + block.z(),
          use.player(), block.location(), color, getConfig().glowTicks)) {
        KeenEyeScan.glimmer(this, use.player(), block, color, getConfig().glowTicks);
      }
    }
    return Outcome.INSTANT;
  }

  private static long key(BlockRef block) {
    return (((long) block.x()) & 0x3FFFFFFL) << 38 | (((long) block.z()) & 0x3FFFFFFL) << 12 | (block.y() & 0xFFFL);
  }

  private record Survey(List<BlockRef> found) {
  }

  @ConfigDescription("While Wildgrowth is around you, ripe crops, bee nests and wild berries nearby glow for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the survey at levels 1, 2 and 3, in blocks.", impact = "Higher values outline further afield.")
    double[] radiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Most blocks outlined per survey, every three seconds.", impact = "Lower values keep the outlines sparse.")
    int maxOutlines = 8;
    @ConfigDoc(value = "Spots looked at for ripe crops per survey.", impact = "Higher values find scattered crops sooner, at a little more work.")
    int samplesPerPulse = 48;
    @ConfigDoc(value = "How long each outline glows, in ticks.", impact = "Higher values keep outlines up between surveys.")
    int glowTicks = 60;
  }
}
