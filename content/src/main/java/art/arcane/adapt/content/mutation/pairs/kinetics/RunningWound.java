package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Swords, first ability: a Charge Lance hit at speed opens a bleed that ignores armor; faster hits bleed longer. */
public final class RunningWound extends PairAbility<RunningWound.Config> {
  static final Id CUE_CUT = Id.adapt("kinetics/running_wound_cut");
  private static final Id HURT = Id.minecraft("entity.player.hurt_sweet_berry_bush");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final int SECOND = 20;
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  public RunningWound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
    requires(KineticsChargeLance.ID, SwordsBloodyBlade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().jogSecondsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().fullSecondsByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && e.from().sameWorld(e.to()) && player.vehicle() == null) {
      KineticsKit.track(runs, e);
    } else {
      runs.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    runs.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || MAGIC.equals(e.damageType()) || !(e.finalDamage() > 0D)) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || !hasParents(combat.attacker())) {
      return;
    }
    double speed = KineticsKit.speed(runs, combat.attacker());
    if (speed >= getConfig().jogSpeed) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, speed);
    }
  }

  private static boolean hasParents(PlayerRef player) {
    return KineticsKit.learned(KineticsChargeLance.ID, player) > 0
        && KineticsKit.learned(SwordsBloodyBlade.ID, player) > 0;
  }

  @Override
  public Outcome run(BlockUse use) {
    Double speed = context(Double.class);
    LivingRef target = use.target();
    PlayerRef p = use.player();
    Config config = getConfig();
    if (speed == null || !Double.isFinite(speed) || target == null || !target.isValid() || target.isDead()
        || !canDamageTarget(p, target) || !Double.isFinite(config.damagePerSecond) || config.damagePerSecond <= 0D
        || !Double.isFinite(config.jogSpeed) || config.jogSpeed <= 0D || !Double.isFinite(config.fullSpeed)
        || config.fullSpeed <= config.jogSpeed || speed < config.jogSpeed) {
      return Outcome.MISSED;
    }
    double share = Math.min(1D, (speed - config.jogSpeed) / (config.fullSpeed - config.jogSpeed));
    int jog = byLevel(config.jogSecondsByLevel, use.level());
    int full = byLevel(config.fullSecondsByLevel, use.level());
    long duration = Math.round(jog + ((double) full - jog) * share);
    if (duration <= 0 || duration > Integer.MAX_VALUE / SECOND) {
      return Outcome.MISSED;
    }
    int seconds = (int) duration;
    Loc body = target.location();
    double side = side(body, p.location());
    FxAttach cut = Fx.attach(this, target, new FxCue(CUE_CUT, KineticsKit.args(this)
        .number("yaw", relativeYaw(p.location().yaw(), body.yaw()))
        .number("side", side)
        .number("height", target.height())
        .number("width", target.width())
        .build()), FxKind.AESTHETIC, p);
    if (!schedulePulse(p, target, body, cut, side, seconds, config.damagePerSecond)) {
      cut.end();
      return Outcome.MISSED;
    }
    return Outcome.lasting(target, seconds * SECOND);
  }

  /** Only arm the next pulse while the wound is allowed to continue. Leaving a claim cannot restart a stopped bleed. */
  private boolean schedulePulse(PlayerRef player, LivingRef target, Loc origin, FxAttach cut, double side,
                                int remaining, double damage) {
    return AdaptApi.scheduler().runEntity(target, () -> {
      if (!isRuntimeRegistered() || !target.isValid() || target.isDead() || !origin.sameWorld(target.location())
          || !AdaptApi.scheduler().owns(player) || !player.isOnline() || player.isDead()
          || !origin.sameWorld(player.location()) || getActiveLevel(player) <= 0 || !hasParents(player)
          || !canDamageTarget(player, target)) {
        cut.end();
        return;
      }
      PeriodicDamage.pulse(target, () -> target.damage(damage, MAGIC, player));
      if (!cut.active()) {
        showDrop(player, target, side);
      }
      if (remaining <= 1 || target.isDead() || !schedulePulse(player, target, origin, cut, side, remaining - 1, damage)) {
        cut.end();
      }
    }, SECOND, cut::end);
  }

  private void showDrop(PlayerRef player, LivingRef target, double side) {
    Loc flank = flank(target, side);
    Fx.now(this, flank, FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .particle(ParticleSpec.dust(SkillMaterial.TRAGOUL_BLOOD, 0.6F), 2, 0.05D, 0.05D, 0.05D, 0D, 0D)
        .sound(HURT, 0.4F, 1.3F);
    PackScene drop = PackScene.open(this, flank, 48D, SECOND + 4, FxKind.AESTHETIC, player, 1D, GearRigs.audience(false));
    if (drop != null) {
      drop.part(PackLook.BLOOD_SMALL, null, Vec3.ZERO, new Vec3(0.3D, 0.3D, 0.3D), Quat.IDENTITY, 0D);
      drop.show();
      drop.later(SECOND - 4, () -> drop.end(4, 1D));
    }
  }

  /** The attacker's heading less the target's body yaw, in degrees from -180 to 180. */
  static double relativeYaw(double heading, double bodyYaw) {
    double yaw = (heading - bodyYaw) % 360D;
    if (yaw > 180D) {
      return yaw - 360D;
    }
    return yaw < -180D ? yaw + 360D : yaw;
  }

  /** The middle of the flank of {@code target} on {@code side}, where the cut sits. */
  static Loc flank(LivingRef target, double side) {
    Loc body = target.location();
    double yaw = Math.toRadians(body.yaw());
    double out = side * (target.width() * 0.5D + 0.02D);
    return body.add(-Math.cos(yaw) * out, target.height() * 0.55D, -Math.sin(yaw) * out);
  }

  /** Which flank of {@code body} faces {@code attacker}: +1 its right, -1 its left. */
  static double side(Loc body, Loc attacker) {
    double yaw = Math.toRadians(body.yaw());
    Vec3 right = new Vec3(-Math.cos(yaw), 0D, -Math.sin(yaw));
    double toward = (attacker.x() - body.x()) * right.x() + (attacker.z() - body.z()) * right.z();
    return toward >= 0D ? 1D : -1D;
  }

  @ConfigDescription("A Charge Lance hit at speed opens a bleed like Bloody Blade's that ignores armor; faster hits bleed longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bleed seconds at a jog at levels 1, 2 and 3.", impact = "Higher values bleed slow hits longer.")
    int[] jogSecondsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Bleed seconds at full charge at levels 1, 2 and 3.", impact = "Higher values bleed full charges longer.")
    int[] fullSecondsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Damage the bleed deals each second.", impact = "Higher values make the bleed deadlier.")
    double damagePerSecond = 1D;
    @ConfigDoc(value = "Run speed that counts as a jog, in blocks per tick.", impact = "Higher values need a faster run.")
    double jogSpeed = 0.18D;
    @ConfigDoc(value = "Run speed that counts as a full charge, in blocks per tick.", impact = "Higher values need a faster run for the longest bleed.")
    double fullSpeed = 0.3D;
  }
}
