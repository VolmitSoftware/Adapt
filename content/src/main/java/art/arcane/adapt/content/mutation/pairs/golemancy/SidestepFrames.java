package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Agility, second ability: golems following you or on guard can slide aside from arrows and
 * tridents, and turn toward the shooter.
 */
public final class SidestepFrames extends PairAbility<SidestepFrames.Config> {
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public SidestepFrames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().dodgeChanceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef)) {
      return;
    }
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || !onDuty(hit.golem())) {
      return;
    }
    int level = getActiveLevel(hit.owner());
    long now = System.currentTimeMillis();
    if (level <= 0 || !golems.ready(hit.golem().id(), now)
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().dodgeChanceByLevel, level)) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.body().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef shooter = use.target();
    if (e == null || !(e.entity() instanceof MobRef golem) || !(e.damager() instanceof ProjectileRef shot)) {
      return Outcome.MISSED;
    }
    Golems.of(golem).ifPresent((GolemHandle handle) -> golems.start(handle.id(), System.currentTimeMillis(),
        byLevel(getConfig().golemCooldownMillisByLevel, use.level())));
    e.setCancelled(true);
    Vec3 flight = shot.velocity();
    Vec3 side = new Vec3(-flight.z(), 0D, flight.x());
    if (side.length() > 1.0E-3D) {
      golem.setVelocity(golem.velocity().add(side.normalize().multiply(getConfig().nudge)));
    }
    if (shooter != null) {
      golem.lookAt(shooter.eyeLocation());
    }
    fx(golem.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.CLOUD, 6, 0.4D);
    return Outcome.INSTANT;
  }

  private static boolean onDuty(GolemHandle handle) {
    return handle.state().mode() == GolemMode.FOLLOW || Golems.runs(handle, GolemCoreType.GUARDIAN);
  }

  @ConfigDescription("Golems following you or on guard can slide aside from arrows and tridents.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a golem slips a shot at levels 1, 2 and 3. 0.15 is 15%.", impact = "Higher values make golems dodge more shots.")
    double[] dodgeChanceByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Time each golem waits between two dodges at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let golems dodge in quick succession.")
    long[] golemCooldownMillisByLevel = {3_000L, 2_000L, 1_000L};
    @ConfigDoc(value = "Sideways speed of the dodge.", impact = "Higher values slide golems farther aside.")
    double nudge = 0.35D;
  }
}
