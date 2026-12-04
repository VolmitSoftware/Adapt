package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Architect leading Discovery, second ability: standing on top of a tall scaffolding column, Keen Eye looks all the way
 * around you and farther than usual, lighting up the hostiles it sees.
 */
public final class LookoutTower extends PairAbility<LookoutTower.Config> {
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");
  private static final Id GLOWING = Id.minecraft("glowing");

  public LookoutTower(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    requires(DiscoveryKeenEye.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnGround() && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    DiscoveryKeenEye keenEye = owned(DiscoveryKeenEye.ID, DiscoveryKeenEye.class);
    if (keenEye == null || Parents.level(keenEye, player) <= 0
        || column(player.world().blockAt(player.location()).relative(BlockFace.DOWN)) < byLevel(getConfig().heightByLevel, use.level())) {
      return Outcome.MISSED;
    }
    double range = byLevel(getConfig().rangeByLevel, use.level());
    int seen = 0;
    for (EntityRef entity : player.nearbyEntities(range, range, range)) {
      if (seen >= getConfig().maxMarked) {
        break;
      }
      if (entity instanceof LivingRef mob && mob.has(EntityTrait.ENEMY) && !mob.isDead()) {
        if (!ArchitectMarks.outline(player, getId().toString(), mob, Rgb.of(0xFF5A4A), getConfig().glowTicks)) {
          AdaptApi.scheduler().runEntity(mob, () -> mob.addEffect(EffectInstance.of(GLOWING, getConfig().glowTicks, 0)));
        }
        seen++;
      }
    }
    return seen > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** How many scaffolds stand in a column from {@code top} down. */
  private int column(BlockRef top) {
    int height = 0;
    BlockRef next = top;
    while (SCAFFOLDING.equals(next.type()) && height < 64) {
      height++;
      next = next.relative(BlockFace.DOWN);
    }
    return height;
  }

  @ConfigDescription("Atop a tall scaffold column, Keen Eye lights up hostiles all around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Scaffolds tall the column must be at levels 1, 2 and 3.", impact = "Lower values work from shorter towers.")
    int[] heightByLevel = {12, 10, 8};
    @ConfigDoc(value = "How far you see from the tower at levels 1, 2 and 3, in blocks.", impact = "Higher values watch farther.")
    double[] rangeByLevel = {36D, 48D, 60D};
    @ConfigDoc(value = "Ticks a seen hostile stays lit.", impact = "Higher values keep marks longer.")
    int glowTicks = 60;
    @ConfigDoc(value = "Most hostiles lit each look.", impact = "Higher values light more at more cost.")
    int maxMarked = 24;
  }
}
