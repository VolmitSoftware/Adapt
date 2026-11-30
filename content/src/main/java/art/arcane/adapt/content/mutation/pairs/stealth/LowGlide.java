package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Kinetics, first ability: dropping into a crouch out of a Surface Skate sprint keeps part of the skate
 * speed instead of braking, and from level 2 the crouched slide veils you while it lasts.
 */
public final class LowGlide extends PairAbility<LowGlide.Config> {
  private final Map<UUID, Step> sprints = new ConcurrentHashMap<>();
  private final Map<UUID, Long> sliding = new ConcurrentHashMap<>();
  private final Cover cover = new Cover();

  public LowGlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("packed_ice"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keptSpeedByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (cover.holds(player.uuid())) {
      Long until = sliding.get(player.uuid());
      if (until == null || System.currentTimeMillis() > until || !player.isSneaking()) {
        cover.release(player);
      } else {
        cover.hold(player);
      }
    }
    Loc to = e.to();
    if (to == null || !player.isSprinting() || player.isSneaking()) {
      return;
    }
    sprints.put(player.uuid(), new Step(to.x() - e.from().x(), to.z() - e.from().z(), System.currentTimeMillis()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      sliding.remove(player.uuid());
      cover.release(player);
      return;
    }
    Step step = sprints.remove(player.uuid());
    if (step == null || System.currentTimeMillis() - step.at() > getConfig().sprintMemoryMillis
        || getActiveLevel(player) <= 0 || !skating(player)) {
      return;
    }
    fire(player, null, player.location(), false, step);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    sprints.remove(e.player().uuid());
    sliding.remove(e.player().uuid());
    cover.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Step step = context(Step.class);
    PlayerRef player = use.player();
    if (step == null || (step.x() * step.x()) + (step.z() * step.z()) < 1.0E-4D) {
      return Outcome.MISSED;
    }
    double kept = byLevel(getConfig().keptSpeedByLevel, use.level());
    Vec3 velocity = player.velocity();
    player.setVelocity(new Vec3(step.x() * kept, velocity.y(), step.z() * kept));
    sliding.put(player.uuid(), System.currentTimeMillis() + getConfig().slideMillis);
    if (use.level() >= getConfig().hiddenFromLevel) {
      cover.hold(player);
    }
    fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).burst(Particles.CLOUD, 4, 0.2D);
    return Outcome.INSTANT;
  }

  private boolean skating(PlayerRef player) {
    KineticsSurfaceSkate skate = StealthKit.enabled(KineticsSurfaceSkate.ID, KineticsSurfaceSkate.class);
    return skate != null && Mutations.level(skate, (Adaptation<?> held) -> held.getActiveLevel(player)) > 0;
  }

  @Override
  public void unregister() {
    sprints.clear();
    sliding.clear();
    cover.clear();
    super.unregister();
  }

  private record Step(double x, double z, long at) {
  }

  @ConfigDescription("A crouch out of a Surface Skate sprint keeps sliding, and hides you from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the skate speed kept when you drop into a crouch at levels 1, 2 and 3.", impact = "Higher values slide you farther.")
    double[] keptSpeedByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Level from which the crouched slide veils you.", impact = "Lower values hide you sooner.")
    int hiddenFromLevel = 2;
    @ConfigDoc(value = "How long a crouched slide lasts for hiding, in milliseconds.", impact = "Higher values keep you hidden longer after the crouch.")
    long slideMillis = 1_500L;
    @ConfigDoc(value = "How recent the last sprint step must be when you crouch, in milliseconds.", impact = "Higher values forgive a late crouch.")
    long sprintMemoryMillis = 250L;
  }
}
