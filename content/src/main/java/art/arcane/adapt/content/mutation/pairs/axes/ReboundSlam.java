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
import art.arcane.adapt.content.adaptation.hunter.HunterJumpBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

/** Axes leading Hunter, second ability: a Ground Smash landed under Hunter's Heights reaches wider and hits harder. */
public final class ReboundSlam extends PairAbility<ReboundSlam.Config> {
  private final SmashLanding landing = new SmashLanding(this);

  public ReboundSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
    requires(HunterJumpBoost.ID);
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
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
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
    HunterJumpBoost heights = owned(HunterJumpBoost.ID, HunterJumpBoost.class);
    if (heights == null || !heights.isEnabled() || !heights.boosted(player)
        || !fire(player, null, player.location(), false, smash)) {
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
    SmashLanding.Smash rebound = smash.wider(byLevel(getConfig().radiusByLevel, use.level()))
        .harder(byLevel(getConfig().damageByLevel, use.level()));
    landing.smash(use.player(), use.center(), rebound);
    AxesKit.cue(this, use.center(), AxesDeclarations.CUE_REBOUND, FxArgs.builder().number("radius", rebound.radius()).build(),
        FxPriority.GAMEPLAY, use.player(),
        () -> GearRigs.shock(this, use.center(), 0.4D, rebound.radius(), GearRigs.ground(use.center(), GearRigs.DUST), 10, FxKind.AESTHETIC,
            use.player(), GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Ground Smash landed while Hunter's Heights is on you after a hit throws wider and harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to the smash radius at levels 1, 2 and 3.", impact = "Higher values reach farther mobs.")
    double[] radiusByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Damage added to the smash at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {2D, 3D, 4D};
  }
}
