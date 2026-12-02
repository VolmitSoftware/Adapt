package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Seaborne leading Ranged, first ability: thrown tridents pierce through to the mob behind their target, bounce on to
 * another from level 2 and home on what you look at from level 3.
 */
public final class SeekingTrident extends PairAbility<SeekingTrident.Config> {
  public SeekingTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().pierceShare, 0), 1);
    statLore(v, level >= getConfig().ricochetLevel ? Format.pc(getConfig().ricochetShare, 0) : "off", 2);
    statLore(v, onOff(level >= getConfig().homingLevel), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    if (player == null || getActiveLevel(player) < getConfig().homingLevel) {
      return;
    }
    fire(player, null, player.eyeLocation(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || AbilityDamage.dealing() || !(e.entity() instanceof LivingRef target) || e.damage() <= 0D
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileLaunchEvent launch = context(ProjectileLaunchEvent.class);
    if (launch != null) {
      return home(use.player(), launch.projectile());
    }
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Set<UUID> struck = new HashSet<>();
    struck.add(target.uuid());
    Vec3 heading = e.damager().location().position().subtract(player.location().position()).withY(0D);
    LivingRef pierced = next(player, target, getConfig().pierceReach, heading, struck);
    boolean landed = false;
    if (pierced != null) {
      strike(player, target, pierced, e.damage() * getConfig().pierceShare);
      struck.add(pierced.uuid());
      landed = true;
    }
    if (use.level() >= getConfig().ricochetLevel) {
      LivingRef bounced = next(player, target, getConfig().ricochetReach, null, struck);
      if (bounced != null) {
        strike(player, target, bounced, e.damage() * getConfig().ricochetShare);
        landed = true;
      }
    }
    return landed ? Outcome.INSTANT : Outcome.MISSED;
  }

  private Outcome home(PlayerRef player, ProjectileRef trident) {
    Loc eye = player.eyeLocation();
    EntityRef seen = player.world().rayTraceEntity(eye.position(), eye.direction(), getConfig().homingRange, 0.5D,
        (EntityRef candidate) -> candidate instanceof LivingRef living && !living.uuid().equals(player.uuid())
            && !living.isDead());
    if (!(seen instanceof LivingRef target) || !canDamageTarget(player, target)) {
      return Outcome.MISSED;
    }
    steer(trident, target, 0);
    Fx.attach(this, trident, new FxCue(SeaborneDeclarations.Cues.SEEK_LINE, FxArgs.builder()
        .entity("target", target.uuid()).build()), FxKind.AESTHETIC, player);
    return Outcome.INSTANT;
  }

  private void steer(ProjectileRef trident, LivingRef target, int ticks) {
    if (ticks > getConfig().homingTicks || !trident.isValid() || trident.isDead() || trident.isInBlock()
        || target.isDead() || !target.isValid() || !trident.location().sameWorld(target.location())) {
      return;
    }
    Vec3 aim = target.location().position().add(0D, target.height() * 0.5D, 0D).subtract(trident.location().position());
    double speed = Math.max(getConfig().homingSpeed, trident.velocity().length());
    if (aim.lengthSquared() > 1.0E-4D) {
      trident.setVelocity(aim.normalize().multiply(speed));
    }
    AdaptApi.scheduler().runEntity(trident, () -> steer(trident, target, ticks + 2), 2);
  }

  private LivingRef next(PlayerRef player, LivingRef from, double reach, Vec3 heading, Set<UUID> skip) {
    Vec3 origin = from.location().position();
    for (LivingRef candidate : SeaborneKit.around(player, from.location(), reach)) {
      if (skip.contains(candidate.uuid()) || candidate instanceof PlayerRef || !canDamageTarget(player, candidate)) {
        continue;
      }
      if (heading != null && candidate.location().position().subtract(origin).withY(0D).dot(heading) <= 0D) {
        continue;
      }
      return candidate;
    }
    return null;
  }

  private void strike(PlayerRef player, LivingRef from, LivingRef to, double damage) {
    AdaptApi.scheduler().runEntity(to, () -> AbilityDamage.deal(to, damage, player));
    Loc a = from.location().add(0D, from.height() * 0.5D, 0D);
    Loc b = to.location().add(0D, to.height() * 0.5D, 0D);
    cue(a, new FxCue(SeaborneDeclarations.Cues.SEEK_STRIKE, FxArgs.builder().vector("to", b.position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> Looks.tetherRig(this, a, b, 8, new Rgb(92, 190, 230), FxKind.AESTHETIC, player));

  }

  @ConfigDescription("Thrown tridents pierce to the mob behind, then ricochet, then home on what you look at.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit the pierced mob behind the target takes.", impact = "Higher values make piercing hit harder.")
    double pierceShare = 0.5D;
    @ConfigDoc(value = "How far behind the target a mob can be to be pierced, in blocks.", impact = "Higher values pierce through looser lines.")
    double pierceReach = 3D;
    @ConfigDoc(value = "Level from which the trident ricochets to another nearby mob.", impact = "Lower values unlock ricochets sooner.")
    int ricochetLevel = 2;
    @ConfigDoc(value = "Share of the hit a ricochet deals.", impact = "Higher values make ricochets hit harder.")
    double ricochetShare = 0.5D;
    @ConfigDoc(value = "Reach of a ricochet in blocks.", impact = "Higher values bounce to farther mobs.")
    double ricochetReach = 6D;
    @ConfigDoc(value = "Level from which thrown tridents home on the creature you look at.", impact = "Lower values unlock homing sooner.")
    int homingLevel = 3;
    @ConfigDoc(value = "How far you can lock onto a creature, in blocks.", impact = "Higher values lock farther targets.")
    double homingRange = 32D;
    @ConfigDoc(value = "Ticks a thrown trident keeps homing.", impact = "Higher values steer longer flights.")
    int homingTicks = 30;
    @ConfigDoc(value = "Least speed of a homing trident in blocks per tick.", impact = "Higher values make homing tridents faster.")
    double homingSpeed = 2D;
  }
}
