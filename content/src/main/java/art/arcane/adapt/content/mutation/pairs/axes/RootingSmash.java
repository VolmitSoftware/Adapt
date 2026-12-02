package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Axes leading Excavation, second ability: a Ground Smash on soft ground sinks the creatures it hits so they come down
 * stuck in place. Soft Fall, which a mutated line keeps, already cushions your own landing on that ground.
 */
public final class RootingSmash extends PairAbility<RootingSmash.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final SmashLanding landing = new SmashLanding(this);

  public RootingSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    landing.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().stuckMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash == null) {
      return;
    }
    Id ground = player.world().blockAt(player.location().add(0D, -0.5D, 0D)).type();
    if (!ExcavationSoftFall.isSoftGround(ground) || !fire(player, null, player.location(), false, smash)) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SmashLanding.Smash smash = context(SmashLanding.Smash.class);
    if (smash == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    landing.smash(player, use.center(), smash);
    int ticks = (int) (byLevel(getConfig().stuckMillisByLevel, use.level()) / 50L) + getConfig().airTicks;
    for (LivingRef target : AxesKit.around(player, use.center(), smash.radius())) {
      if (canDamageTarget(player, target)) {
        target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().slowAmplifier));
        target.setVelocity(new Vec3(0D, -getConfig().sink, 0D));
        AxeFidelity.layer(target, AxesDeclarations.LAYER_ROOTED, 1, ticks);
      }
    }
    AxesKit.cue(this, use.center(), AxesDeclarations.CUE_DIRT_RIPPLE, FxArgs.builder().number("radius", smash.radius()).build(),
        FxPriority.GAMEPLAY, player,
        () -> GearRigs.shock(this, use.center(), 0.4D, smash.radius(), Id.minecraft("rooted_dirt"), 10, FxKind.AESTHETIC, player, GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Ground Smash on soft ground sinks the creatures it hits so they land stuck in place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long struck creatures stay stuck at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold them longer.")
    long[] stuckMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Ticks added to the hold to cover the time aloft.", impact = "Raise it if creatures land free.")
    int airTicks = 10;
    @ConfigDoc(value = "Slowness amplifier that holds creatures in place.", impact = "Higher values hold them firmer.")
    int slowAmplifier = 6;
    @ConfigDoc(value = "Downward speed that drives struck creatures into the ground.", impact = "Higher values sink them faster.")
    double sink = 0.6D;
  }
}
