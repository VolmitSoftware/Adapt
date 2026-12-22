package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Chronos, second ability: a Time Bomb that bursts into a Frozen Moment field ages the hostile mobs
 * it catches by a season. Each loses a share of its current health over four magic pulses and is weakened and slowed
 * meanwhile; players where PvP is allowed take a small capped share.
 */
public final class AutumnFuse extends PairAbility<AutumnFuse.Config> {
  static final String CUE = "autumn_fuse";
  static final String AGED_CUE = "autumn_fuse_aged";
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final ParticleSpec CHERRY_LEAVES = ParticleSpec.of(Id.minecraft("cherry_leaves"));
  private static final Id GRASS_BREAK = Id.minecraft("block.grass.break");
  private static final Id DRIPLEAF_TILT = Id.minecraft("block.big_dripleaf.tilt_down");

  private final Map<UUID, Long> agedAt = new ConcurrentHashMap<>();

  public AutumnFuse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dead_bush"));
    requires(FrozenMoment.ID);
    FrozenMoment.listen(getId(),
        (PlayerRef owner, int level, Loc center, double radius, int ticks) -> burst(owner, center));
  }

  /** A Time Bomb of {@code owner}'s burst into a field at {@code center}. */
  void burst(PlayerRef owner, Loc center) {
    if (isEnabled() && getActiveLevel(owner) > 0) {
      fire(owner, null, center, false, new Burst(center));
    }
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    agedAt.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Burst burst = context(Burst.class);
    if (burst == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    Config config = getConfig();
    int level = use.level();
    Loc center = burst.center();
    double radius = byLevel(config.radiusByLevel, level);
    long now = AdaptApi.clock().millis();
    agedAt.values().removeIf((Long at) -> now - at >= config.gateMillis);
    int aged = 0;
    double total = 0D;
    for (EntityRef nearby : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(nearby instanceof LivingRef living) || living.uuid().equals(owner.uuid()) || !living.isValid()
          || living.isDead() || !living.location().sameWorld(center)
          || living.location().distanceSquared(center) > radius * radius || agedAt.containsKey(living.uuid())
          || Minions.isMinion(living) || !TargetRules.harmable(this, owner, living)) {
        continue;
      }
      double share = share(living, level);
      if (share <= 0D) {
        continue;
      }
      agedAt.put(living.uuid(), now);
      age(owner, living, share, living instanceof PlayerRef ? config.playerWeaknessAmplifier : config.weaknessAmplifier,
          !(living instanceof PlayerRef));
      aged++;
      total += share;
    }
    burstFx(owner, center, radius);
    if (aged > 0) {
      addStat(owner, "herbalism.autumn-fuse.aged", aged);
      addStat(owner, "herbalism.autumn-fuse.damage", total);
    }
    return Outcome.QUIET;
  }

  /** The health {@code living} loses over the pulses: a share of its current health, capped; 0 when it is no target. */
  double share(LivingRef living, int level) {
    Config config = getConfig();
    double health = Math.max(0D, living.health());
    if (living instanceof PlayerRef) {
      return Math.min(config.pvpCap, health * config.pvpShare);
    }
    if (!living.has(EntityTrait.ENEMY) && !living.has(EntityTrait.MONSTER)) {
      return 0D;
    }
    double share = Math.min(byLevel(config.capByLevel, level), health * byLevel(config.shareByLevel, level));
    return TargetRules.isBoss(living) ? share * config.bossScale : share;
  }

  private void age(PlayerRef owner, LivingRef target, double share, int weakness, boolean slow) {
    Config config = getConfig();
    int pulses = Math.max(1, config.pulses);
    long gap = Math.max(1L, config.agingTicks / pulses);
    target.addEffect(EffectInstance.of(WEAKNESS, config.agingTicks, weakness).withParticles(false));
    if (slow) {
      target.addEffect(EffectInstance.of(SLOWNESS, config.agingTicks, config.slownessAmplifier).withParticles(false));
    }
    double each = share / pulses;
    for (int pulse = 0; pulse < pulses; pulse++) {
      AdaptApi.scheduler().runEntity(target, () -> pulse(owner, target, each), gap * (pulse + 1L));
    }
  }

  private void pulse(PlayerRef owner, LivingRef target, double amount) {
    if (!target.isValid() || target.isDead() || !owner.isOnline()) {
      return;
    }
    PeriodicDamage.pulse(target, () -> AbilityDamage.dealAs(target, amount, MAGIC, owner));
    HerbalismFidelity.cue(this, target, AGED_CUE, FxArgs.builder().number("height", target.height()).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(CHERRY_LEAVES, 2, 0D, target.height() * 0.7D, 0D, 0.25D, 0D));
  }

  private void burstFx(PlayerRef owner, Loc center, double radius) {
    FxArgs args = FxArgs.builder().number("radius", radius).build();
    HerbalismFidelity.cue(this, center, CUE, args, FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback
            .particle(CHERRY_LEAVES, 12, 0D, 0.6D, 0D, radius * 0.5D, 0D)
            .particle(Particles.COMPOSTER, 6, 0D, 0.3D, 0D, radius * 0.4D, 0D)
            .sound(GRASS_BREAK, 0.9F, 0.7F)
            .sound(DRIPLEAF_TILT, 0.7F, 0.8F));
  }

  private record Burst(Loc center) {
  }

  @ConfigDescription("Your Time Bomb ages the hostile mobs it catches: they lose a share of their health over a few seconds and weaken.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the burst a mob must stand within at levels 1, 2 and 3.", impact = "Higher values age a wider crowd.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Share of a hostile mob's current health it loses at levels 1, 2 and 3.", impact = "Higher values take more of every mob's health.")
    double[] shareByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Most damage one hostile mob takes from one burst at levels 1, 2 and 3.", impact = "Higher values let it bite deeper into big mobs.")
    double[] capByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Share of the aging a boss takes.", impact = "Higher values age bosses harder.")
    double bossScale = 0.25D;
    @ConfigDoc(value = "Share of a player's current health they lose where PvP is allowed.", impact = "Higher values hit enemy players harder.")
    double pvpShare = 0.1D;
    @ConfigDoc(value = "Most damage one player takes from one burst.", impact = "Higher values hit enemy players harder.")
    double pvpCap = 4D;
    @ConfigDoc(value = "Ticks the aging, weakness and slowness last.", impact = "Lower values land the damage sooner.")
    int agingTicks = 80;
    @ConfigDoc(value = "Damage pulses the aging is split into.", impact = "More pulses spread it more evenly.")
    int pulses = 4;
    @ConfigDoc(value = "Weakness strength on aged mobs; 1 is Weakness II.", impact = "Higher values weaken aged mobs more.")
    int weaknessAmplifier = 1;
    @ConfigDoc(value = "Weakness strength on aged players; 0 is Weakness I.", impact = "Higher values weaken aged players more.")
    int playerWeaknessAmplifier = 0;
    @ConfigDoc(value = "Slowness strength on aged mobs; 0 is Slowness I.", impact = "Higher values slow aged mobs more.")
    int slownessAmplifier = 0;
    @ConfigDoc(value = "Milliseconds before the same mob can be aged again.", impact = "Lower values let bursts stack on one mob.")
    long gateMillis = 10_000L;
  }
}
