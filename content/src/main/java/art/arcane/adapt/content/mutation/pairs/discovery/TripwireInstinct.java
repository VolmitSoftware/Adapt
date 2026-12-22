package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Hunter, second ability: your placed snares leap onto creatures you have studied or read when they
 * come within reach, root hostiles, catch animals for the lead and leave the catch fully followed for Blood Trail.
 */
public final class TripwireInstinct extends PairAbility<TripwireInstinct.Config> {
  static final Id CUE = Id.adapt("discovery/tripwire_instinct");
  private final Map<HunterSnares.Snare, Long> rested = new ConcurrentHashMap<>();

  public TripwireInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(reach(level), 0), 1);
    statLore(v, Format.duration(rootTicks(level) * 50D, 1), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    rested.values().removeIf((Long until) -> until <= now);
    HunterSnareLine line = owned(HunterSnareLine.ID, HunterSnareLine.class);
    if (line == null) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player == null) {
        continue;
      }
      for (HunterSnares.Snare snare : line.liveSnares(player)) {
        AdaptApi.scheduler().runAt(snare.location(), () -> scan(player, snare));
      }
    }
  }

  void scan(PlayerRef player, HunterSnares.Snare snare) {
    int level = getActiveLevel(player);
    long now = AdaptApi.clock().millis();
    Long ready = rested.get(snare);
    if (level <= 0 || snare.charges() <= 0 || (ready != null && now < ready)) {
      return;
    }
    LivingRef prey = nearestKnown(player, snare.location(), reach(level));
    if (prey != null) {
      AdaptApi.scheduler().runEntity(prey, () -> leap(player, snare, prey, level));
    }
  }

  private @Nullable LivingRef nearestKnown(PlayerRef player, Loc at, double reach) {
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), reach, reach, reach)) {
      if (!(entity instanceof LivingRef creature) || !catchable(player, creature)) {
        continue;
      }
      double distance = creature.location().distance(at);
      if (distance <= reach && distance < bestDistance) {
        best = creature;
        bestDistance = distance;
      }
    }
    return best;
  }

  boolean catchable(PlayerRef player, LivingRef creature) {
    return !(creature instanceof PlayerRef) && creature.isValid() && !creature.isDead() && !TargetRules.claimed(creature)
        && !TargetRules.isBoss(creature) && !HunterSnares.rootImmune(creature)
        && TargetRules.harmable(this, player, creature) && known(player, creature);
  }

  private boolean known(PlayerRef player, LivingRef creature) {
    return SpeciesBank.has(player, creature.type())
        || InsightReads.readWithin(player, creature, getConfig().readWindowMillis);
  }

  private void leap(PlayerRef player, HunterSnares.Snare snare, LivingRef prey, int level) {
    HunterSnares snares = HunterSnares.of(player);
    if (snares == null || !catchable(player, prey)) {
      return;
    }
    Loc from = snare.location();
    if (!snares.catchMob(player, snare, prey)) {
      return;
    }
    rested.put(snare, AdaptApi.clock().millis() + getConfig().leapCooldownMillis);
    fire(player, prey, from, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef prey = use.target();
    Loc from = use.at();
    if (prey == null || from == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (HunterSnares.rootable(prey)) {
      int ticks = rootTicks(use.level());
      AdaptAttributeService.get().applyTimed(prey, getId().toString(), "root", Attributes.MOVEMENT_SPEED,
          getConfig().rootSpeedShare, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
      prey.setVelocity(Vec3.ZERO);
    }
    HunterBloodTrail trail = owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (trail != null && trail.isEnabled() && trail.getActiveLevel(player) > 0) {
      trail.wounds.markFollowed(player, prey);
    }
    Loc feet = prey.location();
    Vec3 hop = from.position().subtract(feet.position());
    cue(feet, new FxCue(CUE, FxArgs.builder().vector("from", hop).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx
            .line(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), hop.x(), hop.y(), hop.z(), 6)
            .particle(Particles.CRIT, 3, 0D, 0.1D, 0D, 0.15D, 0.02D)
            .sound(Sounds.BLOCK_TRIPWIRE_CLICK_ON, 0.8F, 1.1F));
    addStat(player, "discovery.tripwire-instinct.leaps", 1);
    return Outcome.QUIET;
  }

  @Override
  public void unregister() {
    rested.clear();
    super.unregister();
  }

  double reach(int level) {
    return Math.max(1D, byLevel(getConfig().reachByLevel, level));
  }

  int rootTicks(int level) {
    return Math.max(1, byLevel(getConfig().rootTicksByLevel, level));
  }

  @ConfigDescription("Your placed snares leap onto creatures you have studied or read when they come close.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far a snare leaps at levels 1, 2 and 3, in blocks.", impact = "Higher values guard more ground.")
    double[] reachByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Shortest root a leap gives a hostile mob at levels 1, 2 and 3, in ticks.", impact = "Higher values hold caught mobs longer.")
    int[] rootTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Movement speed share a leap root takes away, from 0 to -1.", impact = "Closer to -1 holds the mob still.")
    double rootSpeedShare = -1D;
    @ConfigDoc(value = "Shortest gap between two leaps of one snare, in milliseconds.", impact = "Lower values let one snare leap more often.")
    long leapCooldownMillis = 3_000L;
    @ConfigDoc(value = "How recent an Insight read must be for its creature to count as known, in milliseconds.", impact = "Higher values keep read creatures known longer.")
    long readWindowMillis = 20_000L;
  }
}
