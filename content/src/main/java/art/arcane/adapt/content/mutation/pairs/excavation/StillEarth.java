package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Excavation leading Chronos, second ability: every slam, Landshaper's or the Earth Mover wave, stops what it hits in
 * time. Creatures freeze in place for 1.5, 2 or 2.5 seconds, bosses for half that, and players are only slowed.
 * Enemy shots that cross the slam's line hang in the air for the same time.
 */
public final class StillEarth extends PairAbility<StillEarth.Config> {
  private static final String ROUTE = "excavation/still_earth";
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public StillEarth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_block"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    Slams.route(ROUTE, this::slammed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().freezeMillisByLevel, level), 1), 1);
  }

  private void slammed(Slams.Slam slam) {
    if (getActiveLevel(slam.owner()) > 0) {
      fire(slam.owner(), null, slam.origin(), false, slam);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Slams.Slam slam = context(Slams.Slam.class);
    if (slam == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    long millis = byLevel(getConfig().freezeMillisByLevel, use.level());
    FrozenMoment moment = owned(FrozenMoment.ID, FrozenMoment.class);
    int frozen = 0;
    for (LivingRef target : slam.hit()) {
      if (stop(owner, moment, target, millis)) {
        frozen++;
      }
    }
    boolean held = moment != null && moment.holdProjectiles(owner, slam.origin(), slam.direction(), slam.length(), millis);
    if (frozen == 0 && !held) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.max(1L, millis / 50L);
    ExcavationFidelity.cue(this, slam.origin(), "still_earth", FxArgs.builder().integer("ticks", ticks)
            .integer("length", slam.length()).integer("hits", frozen).flag("held", held)
            .vector("direction", slam.direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 6, 0, 0.5D, 0, 0.5D, 0.02D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.7F, 0.8F));
    for (LivingRef target : slam.hit()) {
      ExcavationFidelity.cue(this, target, "still_earth", FxArgs.builder().integer("ticks", ticks).flag("mob", true).build(), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter ignored) -> {
          });
    }
    return Outcome.INSTANT;
  }

  private boolean stop(PlayerRef owner, FrozenMoment moment, LivingRef target, long millis) {
    if (!target.isValid() || target.isDead() || target.uuid().equals(owner.uuid())) {
      return false;
    }
    if (target instanceof PlayerRef) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier)
          .withAmbient(true));
      return true;
    }
    if (TargetRules.isBoss(target)) {
      ChronosRoot.freeze(target, (int) Math.max(1L, (long) (millis * getConfig().bossShare / 50D)),
          getConfig().slownessAmplifier);
      return true;
    }
    if (moment != null && moment.freeze(owner, target, millis)) {
      return true;
    }
    if (moment == null) {
      ChronosRoot.freeze(target, (int) Math.max(1L, millis / 50L), getConfig().slownessAmplifier);
      return true;
    }
    return false;
  }

  @ConfigDescription("Creatures a slam hits freeze in place and shots crossing its line hang in the air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Freeze length at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold the crowd longer.")
    long[] freezeMillisByLevel = {1500L, 2000L, 2500L};
    @ConfigDoc(value = "Share of the freeze a boss gets.", impact = "Higher values hold bosses longer.")
    double bossShare = 0.5D;
    @ConfigDoc(value = "Slowness a hit player gets, in ticks.", impact = "Higher values slow players longer; players are never frozen.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier a hit player gets.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Slowness amplifier of the stop where ticks cannot be stopped outright.", impact = "Higher values hold the mob more firmly.")
    int slownessAmplifier = 6;
  }
}
