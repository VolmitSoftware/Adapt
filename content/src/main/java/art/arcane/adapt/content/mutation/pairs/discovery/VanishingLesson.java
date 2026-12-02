package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Discovery leading Stealth, third ability: when Experimental Resistance saves you, you drop into a Smoke Pellet
 * cloud and nearby mobs lose you.
 */
public final class VanishingLesson extends PairAbility<VanishingLesson.Config> {
  private final StatWatch saves = new StatWatch();
  private final StealthSmoke smoke = new StealthSmoke(this, this::cloudFx);

  public VanishingLesson(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cloudSeconds(level) * 1000D, 1), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      saves.before(player.uuid(), statOf(player, StatWatch.RESIST_SAVES));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && saves.rose(player.uuid(), statOf(player, StatWatch.RESIST_SAVES))) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    smoke.onTarget(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    saves.forget(e.player().uuid());
    smoke.forget(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int pulses = Math.max(1, (int) Math.round(cloudSeconds(use.level()) * 20D / StealthSmoke.PULSE_INTERVAL_TICKS));
    smoke.release(player, player.location(), Math.max(1D, getConfig().radius), pulses);
    return Outcome.lasting(player, pulses * StealthSmoke.PULSE_INTERVAL_TICKS);
  }

  @Override
  public void unregister() {
    smoke.close();
    super.unregister();
  }

  private void cloudFx(PlayerRef cause, Loc center, double radius, int pulsesLeft) {
    fx(center, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause)
        .particle(Particles.SMOKE, (int) Math.max(8, radius * 6), 0, 0, 0, radius * 0.55D, 0.01D)
        .particle(Particles.CAMPFIRE_COSY_SMOKE, (int) Math.max(2, radius), 0, 0, 0, radius * 0.5D, 0.005D);
  }

  double cloudSeconds(int level) {
    return Math.max(0.5D, byLevel(getConfig().cloudSecondsByLevel, level));
  }

  @ConfigDescription("When Experimental Resistance saves you, you drop into a smoke cloud and nearby mobs lose you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the cloud lasts at levels 1, 2 and 3, in seconds.", impact = "Higher values keep you hidden longer.")
    double[] cloudSecondsByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Radius of the cloud in blocks.", impact = "Higher values hide you over a wider area.")
    double radius = 3D;
  }
}
