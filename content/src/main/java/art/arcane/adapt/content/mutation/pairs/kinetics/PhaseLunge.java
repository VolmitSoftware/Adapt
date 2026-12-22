package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.RayHit;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Rift, third ability: a spear lunge at a mob out of reach blinks you to it, and Charge Lance counts the gap as speed. */
public final class PhaseLunge extends PairAbility<PhaseLunge.Config> {
  private static final Id CUE_TEAR = Id.adapt("kinetics/phase_lunge");
  private final Map<UUID, Credit> credits = playerState();

  public PhaseLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("purpur_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityLungeEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || getActiveLevel(p) <= 0) {
      return;
    }
    Loc eye = p.eyeLocation();
    RayHit ray = p.world().rayTrace(eye.position(), eye.direction(), byLevel(getConfig().rangeByLevel, getActiveLevel(p)),
        false, 0.4D, (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(p.uuid()));
    if (ray != null && ray.entity() instanceof LivingRef target && eye.distance(target.location()) > getConfig().reach) {
      fire(p, target, target.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || credits.isEmpty()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    Credit credit = combat == null ? null : credits.get(combat.attacker().uuid());
    if (credit == null || !credit.target().equals(combat.target().uuid())) {
      return;
    }
    credits.remove(combat.attacker().uuid());
    if (System.currentTimeMillis() <= credit.until()) {
      e.setDamage(e.damage() * (1D + credit.bonus()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !target.isValid() || !canDamageTarget(p, target)) {
      return Outcome.MISSED;
    }
    Vec3 flat = target.location().position().subtract(p.location().position()).withY(0D);
    if (flat.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Loc from = p.location();
    Vec3 back = flat.normalize().multiply(getConfig().standOff + (target.width() * 0.5D));
    Loc destination = target.location().add(-back.x(), 0D, -back.z()).withRotation(from.yaw(), from.pitch());
    if (!clear(destination)) {
      return Outcome.MISSED;
    }
    destination = RiftBlink.admitPredicted(this, p, from, destination);
    if (destination == null) {
      return Outcome.MISSED;
    }
    double crossed = from.distance(destination);
    Vec3 offset = destination.position().subtract(from.position());
    if (MotionPush.blink(p, offset)) {
      cue(from.add(0D, 1D, 0D), new FxCue(CUE_TEAR, KineticsKit.args(this).number("dx", offset.x()).number("dy", offset.y())
          .number("dz", offset.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    } else {
      RiftBlink.departFx(this, p, from, destination);
      p.teleport(destination, TeleportCause.PLUGIN);
    }
    if (KineticsKit.learned(KineticsChargeLance.ID, p) > 0) {
      double speed = crossed / getConfig().creditTicks;
      credits.put(p.uuid(), new Credit(target.uuid(),
          KineticsChargeLance.chargeBonus(speed, 0D, getConfig().speedFactor, getConfig().bonusCap),
          System.currentTimeMillis() + getConfig().creditMillis));
    }
    return Outcome.INSTANT;
  }

  private static boolean clear(Loc at) {
    BlockRef feet = at.world().blockAt(at);
    return feet.isPassable() && feet.relative(BlockFace.UP).isPassable() && !feet.isLiquid()
        && feet.relative(BlockFace.DOWN).isSolid();
  }

  private record Credit(UUID target, double bonus, long until) {
  }

  @ConfigDescription("A spear lunge at a mob out of reach blinks you to it, and Charge Lance counts the distance crossed as speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest mob the lunge blinks to at levels 1, 2 and 3, in blocks.", impact = "Higher values close bigger gaps.")
    double[] rangeByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Distance a mob must be beyond to blink, in blocks.", impact = "Higher values keep short lunges as plain lunges.")
    double reach = 3.5D;
    @ConfigDoc(value = "Gap left in front of the mob after the blink, in blocks.", impact = "Higher values land you farther from the mob.")
    double standOff = 1D;
    @ConfigDoc(value = "Ticks the blink counts as for Charge Lance's speed.", impact = "Lower values count the blink as faster.")
    double creditTicks = 8D;
    @ConfigDoc(value = "Speed bonus per block per tick, as Charge Lance counts it.", impact = "Higher values make the blink hit harder.")
    double speedFactor = 2D;
    @ConfigDoc(value = "Most speed bonus, as a share of damage.", impact = "Higher values allow harder blink hits.")
    double bonusCap = 1.25D;
    @ConfigDoc(value = "Time the speed credit waits for the hit, in milliseconds.", impact = "Higher values leave longer to strike.")
    long creditMillis = 1500L;

    public Config() {
      cooldownMillisByLevel = new long[]{14_000L, 11_000L, 8_000L};
    }
  }
}
