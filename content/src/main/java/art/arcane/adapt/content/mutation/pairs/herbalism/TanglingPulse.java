package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Herbalism leading Swords, second ability: while you hold a sword, the growth pulse around you roots the hostile mobs
 * standing on grass or crops, slowing them as Hamstring does.
 */
public final class TanglingPulse extends PairAbility<TanglingPulse.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Set<Id> ROOTING_GROUND = Set.of(Id.minecraft("grass_block"), Id.minecraft("farmland"),
      Id.minecraft("moss_block"), Id.minecraft("dirt"), Id.minecraft("rooted_dirt"));

  public TanglingPulse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hanging_roots"));
    requires(HerbalismGrowthAura.ID);
    setInterval(850);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().slowTicks * 50L, 0), 2);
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
    int level = getActiveLevel(player);
    if (level <= 0 || !ItemKinds.isSword(player.inventory().mainHand())
        || HerbalismParts.level(HerbalismGrowthAura.ID, player) <= 0) {
      return;
    }
    double radius = byLevel(getConfig().radiusByLevel, level);
    List<LivingRef> rooted = new ArrayList<>();
    for (EntityRef entity : player.nearbyEntities(radius, 2D, radius)) {
      if (entity instanceof LivingRef living && entity.has(EntityTrait.MONSTER) && !living.isDead()
          && rooted.size() < getConfig().maxMobs && onGrowth(living)) {
        rooted.add(living);
      }
    }
    if (!rooted.isEmpty()) {
      fire(player, null, player.location(), false, new Rooted(rooted));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Rooted rooted = context(Rooted.class);
    if (rooted == null) {
      return Outcome.MISSED;
    }
    for (LivingRef mob : rooted.mobs()) {
      mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
      HerbalismFidelity.layer(mob, "vine_wrap", null, getConfig().slowTicks);
      HerbalismFidelity.cue(this, mob.location(), "vine_snare", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter fx) -> fx
              .particle(Particles.COMPOSTER, 6, 0, 0.1D, 0, 0.4D, 0.02D)
              .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.5F, 0.7F));
    }
    return Outcome.INSTANT;
  }

  private static boolean onGrowth(LivingRef mob) {
    BlockRef feet = mob.world().blockAt(mob.location());
    return feet.state().age() >= 0 || ROOTING_GROUND.contains(feet.relative(0, -1, 0).type());
  }

  private record Rooted(List<LivingRef> mobs) {
  }

  @ConfigDescription("With a sword drawn, the growth pulse roots hostile mobs on grass or crops near you and slows them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the roots around you at levels 1, 2 and 3, in blocks.", impact = "Higher values root mobs further out.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How long a rooted mob stays slowed, in ticks.", impact = "Higher values hold mobs back longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier the roots give, 0 for Slowness I.", impact = "Higher values slow rooted mobs more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Most mobs one pulse roots.", impact = "Lower values keep each pulse's work small.")
    int maxMobs = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
