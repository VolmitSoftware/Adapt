package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Rift, third ability: a shot Untouchable makes miss while you sprint goes through a rift and comes out
 * behind its shooter, flying at its back with its damage multiplied.
 */
public final class ReturnRift extends PairAbility<ReturnRift.Config> {
  static final Id CUE = Id.adapt("agility/return_rift");
  /** The game grows a creature's box by 0.3 when it looks for a projectile's hit. */
  private static final double BODY_CLEARANCE = 0.5D;
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();

  public ReturnRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(Untouchable.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageMultiplierByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().maxShooterDistance, 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      dodges.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    ProjectileRef shot = dodges.dodged(e);
    if (shot != null && e.entity() instanceof PlayerRef player && player.isSprinting() && shot.shooter() instanceof LivingRef shooter) {
      fire(player, shooter, shot.location(), false, shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef shot = context(ProjectileRef.class);
    PlayerRef player = use.player();
    if (shot == null || !(use.target() instanceof LivingRef shooter) || shooter.uuid().equals(player.uuid())
        || !shooter.isValid() || shooter.isDead() || TargetRules.isBoss(shooter)) {
      return Outcome.MISSED;
    }
    boolean byPlayer = shooter instanceof PlayerRef;
    double reach = byPlayer ? getConfig().playerMaxDistance : getConfig().maxShooterDistance;
    if (!shot.location().sameWorld(shooter.location()) || shot.location().distance(shooter.location()) > reach
        || !TargetRules.harmable(this, player, shooter)) {
      return Outcome.MISSED;
    }
    double factor = byPlayer ? getConfig().playerMultiplier : byLevel(getConfig().damageMultiplierByLevel, use.level());
    Loc from = shot.location();
    Loc behind = behind(shooter);
    if (!SafeTeleport.admits(this, player, shot, behind)
        || !ProjectileReturn.reverse(this, shot, player, shooter, factor, behind, (ProjectileRef copy) -> {
        })) {
      return Outcome.MISSED;
    }
    Vec3 crossed = behind.position().subtract(from.position());
    cue(from, new FxCue(CUE, AgilityMoves.args(this).number("dx", crossed.x()).number("dy", crossed.y())
            .number("dz", crossed.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.PORTAL, 8, 0.3D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.7F));
    return Outcome.QUIET;
  }

  /** The spot {@code behindBlocks} straight behind the shooter's facing, further for one too wide to clear, at its feet. */
  private Loc behind(EntityRef shooter) {
    Loc at = shooter.location();
    Vec3 facing = at.direction().withY(0D);
    // A shot that starts inside a creature's box never hits it; the corner is the furthest point of the box.
    double blocks = Math.max(getConfig().behindBlocks, shooter.width() * Math.sqrt(0.5D) + BODY_CLEARANCE);
    Vec3 back = facing.lengthSquared() < 1.0E-6D ? Vec3.ZERO : facing.normalize().multiply(-blocks);
    return new Loc(at.world(), at.x() + back.x(), at.y(), at.z() + back.z(), at.yaw(), at.pitch());
  }

  @ConfigDescription("Shots you sidestep while sprinting come out behind their shooter and hit it in the back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage of a returned shot as a multiple of what it would have dealt, at levels 1, 2 and 3.", impact = "Higher values punish shooters harder.")
    double[] damageMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Farthest a mob shooter can be from the sidestepped shot and still be hit, in blocks.", impact = "Higher values return shots from further away.")
    double maxShooterDistance = 32D;
    @ConfigDoc(value = "Farthest a player shooter can be from the sidestepped shot and still be hit, in blocks.", impact = "Higher values return a player's shots from further away.")
    double playerMaxDistance = 24D;
    @ConfigDoc(value = "Damage multiple of a shot returned to the player who fired it.", impact = "Higher values make returned player shots hurt more.")
    double playerMultiplier = 1D;
    @ConfigDoc(value = "Blocks behind the shooter the shot comes out.", impact = "Higher values start the returned shot further behind it.")
    double behindBlocks = 1.5D;
  }
}
