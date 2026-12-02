package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RicochetHandoff;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Golemancy, second ability: your arrow bounces off one of your iron golems, as Ricochet Bolt bounces,
 * toward the mob that golem is fighting, and hits harder for the bounce.
 */
public final class GolemRicochet extends PairAbility<GolemRicochet.Config> {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final ProjectileMemo<Integer> BOUNCES = ProjectileMemo.create();
  private final RicochetHandoff handoff = new RicochetHandoff("Golem Ricochet");

  public GolemRicochet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bouncesByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null || !(e.hitEntity() instanceof MobRef golem) || !IRON_GOLEM.equals(golem.type())
        || !OwnedGolems.ownedBy(golem, player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, golem, golem.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Integer bounces = BOUNCES.get(e.damager());
    PlayerRef player = bounces == null ? null : ArrowShots.archer(e, getConfig().projectiles);
    if (player != null) {
      e.setDamage(e.damage() * (1D + (bounces * byLevel(getConfig().bonusByLevel, Math.max(1, getActiveLevel(player))))));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || !(use.target() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = e.projectile();
    LivingRef foe = golem.target();
    int done = BOUNCES.getOrDefault(arrow, 0);
    if (foe == null || !foe.isValid() || foe.isDead() || done >= byLevel(getConfig().bouncesByLevel, use.level())) {
      e.setCancelled(true);
      return Outcome.MISSED;
    }
    Loc from = golem.location().add(0D, golem.height() * 0.75D, 0D);
    Vec3 aim = foe.location().add(0D, foe.height() * 0.5D, 0D).position().subtract(from.position());
    if (aim.lengthSquared() < 1.0E-4D) {
      return Outcome.MISSED;
    }
    Vec3 velocity = aim.normalize().multiply(Math.max(getConfig().leastSpeed, arrow.velocity().length()));
    Loc start = from.add(aim.normalize().multiply(golem.width()));
    int count = done + 1;
    double speed = velocity.length();
    if (!ArrowShots.movable(arrow)) {
      e.setCancelled(true);
      BOUNCES.set(arrow, count);
      HeartseekerGuidance.fly(arrow, foe.location().add(0D, foe.height() * 0.5D, 0D).position()
          .subtract(arrow.location().position()), speed);
      HeartseekerGuidance.home(this, arrow, foe, getConfig().homeDegreesPerTick, getConfig().homeTicks, speed);
      cue(from, new FxCue(RangedPairCues.GOLEM_RICOCHET, FxArgs.builder().vector("direction", velocity).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D));
      return Outcome.INSTANT;
    }
    ProjectileRef copy = handoff.relaunch(arrow, start, velocity, use.player(), (ProjectileRef next) -> {
      BOUNCES.set(next, count);
      HeartseekerGuidance.fly(next, velocity, speed);
    });
    e.setCancelled(true);
    if (copy == null) {
      return Outcome.MISSED;
    }
    arrow.remove();
    HeartseekerGuidance.home(this, copy, foe, getConfig().homeDegreesPerTick, getConfig().homeTicks, speed);
    cue(from, new FxCue(RangedPairCues.GOLEM_RICOCHET, FxArgs.builder().vector("direction", velocity).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows bounce off your iron golems toward the mob each one is fighting, and hit harder for it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Golem bounces per arrow at levels 1, 2 and 3.", impact = "Higher values chain through more golems.")
    int[] bouncesByLevel = {1, 1, 2};
    @ConfigDoc(value = "Extra damage per bounce at levels 1, 2 and 3.", impact = "Higher values make bounced arrows hit harder.")
    double[] bonusByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Least speed of a bounced arrow, in blocks per tick.", impact = "Higher values keep slow arrows lively off the bounce.")
    double leastSpeed = 1.5D;
    @ConfigDoc(value = "Degrees a bounced arrow turns toward the golem's foe each tick.", impact = "Higher values bend harder onto the foe.")
    double homeDegreesPerTick = 12D;
    @ConfigDoc(value = "Longest a bounced arrow keeps turning toward the golem's foe, in ticks.", impact = "Higher values chase a moving foe longer.")
    int homeTicks = 60;
  }
}
