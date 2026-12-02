package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedFloaters;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedSnares;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Blocking, second ability: an arrow loosed soon after a Bulwark Bash flies fully drawn, and Floaters
 * lifts the bashed mob when that arrow hits it.
 */
public final class BashShot extends PairAbility<BashShot.Config> {
  private static final ProjectileMemo<Lift> LIFTS = ProjectileMemo.create();
  private final Map<UUID, Boolean> shieldReady = playerState();
  private final Map<UUID, Bash> bashes = playerState();

  public BashShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().floatersLevelByLevel, level), 2);
  }

  @Handle(priority = EventPriority.LOW)
  public void before(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      shieldReady.put(player.uuid(), !player.hasCooldown(ArrowShots.SHIELD));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !Boolean.TRUE.equals(shieldReady.remove(player.uuid()))
        || e.isCancelled() || !(e.entity() instanceof LivingRef target)
        || !BlockingShields.isShield(player.inventory().offHand()) || !player.hasCooldown(ArrowShots.SHIELD)) {
      return;
    }
    bashes.put(player.uuid(), new Bash(target, AdaptApi.clock().tick()));
    if (getActiveLevel(player) > 0) {
      RangedFidelity.outline(player, "bash", target, new Rgb(170, 140, 90),
          byLevel(getConfig().windowTicksByLevel, getActiveLevel(player)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !bashes.containsKey(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void hit(EntityDamageByEntityEvent e) {
    Lift lift = LIFTS.get(e.damager());
    if (lift == null || e.isCancelled() || !lift.target().equals(e.entity().uuid()) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    LIFTS.remove(e.damager());
    RangedFloaters floaters = PairAbility.owned(RangedFloaters.ID, RangedFloaters.class);
    if (floaters == null || !floaters.isEnabled()) {
      return;
    }
    RangedSnares.levitate(target, floaters.getDurationTicks(lift.floatersLevel()), floaters.getAmplifier(lift.floatersLevel()));
    cue(target, FxCue.of(RangedPairCues.BASH_LIFT), FxPriority.COMBAT, FxKind.AESTHETIC, null,
        (FxEmitter emitter) -> emitter.column(Particles.END_ROD, 8, 1.8D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shieldReady.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    Bash bash = bashes.remove(player.uuid());
    if (shot == null || bash == null
        || AdaptApi.clock().tick() - bash.tick() > byLevel(getConfig().windowTicksByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = ArrowShots.arrow(shot);
    Vec3 velocity = arrow.velocity();
    double speed = velocity.length();
    if (speed > 1.0E-3D && speed < getConfig().fullDrawSpeed) {
      arrow.setVelocity(velocity.multiply(getConfig().fullDrawSpeed / speed));
    }
    arrow.setCritical(true);
    if (bash.target().isValid()) {
      LIFTS.set(arrow, new Lift(bash.target().uuid(), byLevel(getConfig().floatersLevelByLevel, use.level())));
    }
    cue(player.location(), new FxCue(RangedPairCues.BASH_SHOT, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 8, 0.4D));
    return Outcome.INSTANT;
  }

  private record Bash(LivingRef target, long tick) {
  }

  private record Lift(UUID target, int floatersLevel) {
  }

  @ConfigDescription("An arrow loosed soon after a Bulwark Bash flies fully drawn, and Floaters lifts the bashed mob when it hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks after a bash in which an arrow gets the full draw, at levels 1, 2 and 3.", impact = "Higher values give more time to switch to the bow.")
    int[] windowTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Floaters level used for the lift at levels 1, 2 and 3.", impact = "Higher values lift the bashed mob longer and higher.")
    int[] floatersLevelByLevel = {1, 2, 3};
    @ConfigDoc(value = "Speed of a fully drawn arrow, in blocks per tick.", impact = "Higher values make the shot fly faster and hit harder.")
    double fullDrawSpeed = 3D;
  }
}
