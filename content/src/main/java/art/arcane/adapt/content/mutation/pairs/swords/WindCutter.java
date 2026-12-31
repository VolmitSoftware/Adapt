package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMoonJump;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Swords leading Kinetics, third ability: a sword swing at the top of a Moon Jump throws a gust, a small Windburst that
 * pushes the creatures around you away.
 */
public final class WindCutter extends PairAbility<WindCutter.Config> {
  public WindCutter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
    requires(KineticsMoonJump.ID);
  }

  private static final int MARKED = 4;
  private static final double[] SWEEP_TURNS = {-35D, 0D, 35D};
  private static final Id PISTON_EXTEND = Id.minecraft("block.piston.extend");

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pushBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if ((e.action() == InteractAction.LEFT_CLICK_AIR || e.action() == InteractAction.LEFT_CLICK_BLOCK)
        && e.hand() == Hand.MAIN_HAND && SwordsKit.isSword(e.item())) {
      swing(e.player());
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef attacker && getActiveLevel(attacker) > 0
        && resolveMeleeContext(e, ItemKinds::isSword) != null) {
      swing(attacker);
    }
  }

  private void swing(PlayerRef player) {
    boolean apex = !player.isOnGround() && Math.abs(player.velocity().y()) <= getConfig().apexSpeed;
    if ((apex || player.isSprinting()) && !player.isFlying() && getActiveLevel(player) > 0
        && SwordsKit.level(player, KineticsMoonJump.ID) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double speed = byLevel(getConfig().pushBlocksByLevel, use.level()) * getConfig().speedPerBlock;
    Vec3 from = player.location().position();
    Vec3 facing = LungeHelpers.facing(player);
    boolean charge = player.isSprinting() && player.isOnGround();
    double radius = charge ? byLevel(getConfig().sweepReachByLevel, use.level()) : getConfig().radius;
    int pushed = 0;
    double reach = 0D;
    List<LivingRef> moved = new ArrayList<>();
    for (LivingRef mob : SwordsKit.around(player, player.location(), radius)) {
      if (pushed >= getConfig().maxPushed || !TargetRules.harmable(this, player, mob)
          || !TargetRules.movable(player, mob) || !player.hasLineOfSight(mob)) {
        continue;
      }
      Vec3 away = mob.location().position().subtract(from).withY(0D);
      Vec3 direction = away.lengthSquared() < 1.0E-6D ? LungeHelpers.facing(player) : away.normalize();
      if (charge && direction.x() * facing.x() + direction.z() * facing.z() < getConfig().minimumFacing) {
        continue;
      }
      mob.setVelocity(direction.multiply(speed).withY(getConfig().lift));
      if (charge) {
        Roots.daze(this, mob, byLevel(getConfig().dazeTicksByLevel, use.level()), player);
      }
      reach += away.length();
      moved.add(mob);
      pushed++;
    }
    if (pushed == 0) {
      return Outcome.MISSED;
    }
    double meanReach = Math.max(1.3D, Math.min(radius, reach / pushed));
    FxArgs.Builder args = FxArgs.builder()
        .number("radius", radius)
        .vector("direction", facing)
        .number("reach", meanReach);
    for (int index = 0; index < Math.min(MARKED, moved.size()); index++) {
      args.entity("m" + index, moved.get(index).uuid());
    }
    Loc feet = player.location();
    cue(feet, new FxCue(SwordsPairCues.WIND_CUTTER, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> {
          emitter.ring(Particles.CLOUD, 1.5D, 16, 0.9D);
          for (double turn : SWEEP_TURNS) {
            Vec3 at = turned(facing, turn).multiply(1.2D);
            emitter.particle(Particles.SWEEP_ATTACK, 1, at.x(), 0.9D, at.z(), 0D, 0D);
          }
          for (LivingRef mob : moved) {
            Loc m = mob.location();
            emitter.particle(Particles.CRIT, 2, m.x() - feet.x(), m.y() - feet.y() + mob.height() * 0.5D, m.z() - feet.z(), 0.2D, 0D);
          }
          emitter.sound(PISTON_EXTEND, 0.6F, 1.4F);
        });
    PackScene gust = SwordsPack.card(this, feet.add(0D, 0.9D, 0D), player, PackLook.GUST_RING, null, 2.6D, 6);
    if (gust != null) {
      gust.move(0, Vec3.ZERO, new Vec3(2D * meanReach, 2D * meanReach, 2D * meanReach), 2);
      gust.later(2, () -> gust.move(0, Vec3.ZERO, new Vec3(2D * radius, 2D * radius, 2D * radius), 4));
    }
    return Outcome.INSTANT;
  }

  private static Vec3 turned(Vec3 facing, double degrees) {
    double radians = Math.toRadians(degrees);
    double cos = Math.cos(radians);
    double sin = Math.sin(radians);
    return new Vec3(facing.x() * cos - facing.z() * sin, 0D, facing.x() * sin + facing.z() * cos);
  }

  @ConfigDescription("A sprinting sword swing parts and dazes a crowd ahead. At the top of a Moon Jump the gust scatters creatures in all directions.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the gust pushes creatures at levels 1, 2 and 3.", impact = "Higher values throw creatures farther.")
    double[] pushBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Push speed per block of push.", impact = "Higher values throw harder for the same distance.")
    double speedPerBlock = 0.3D;
    @ConfigDoc(value = "Upward speed of the push.", impact = "Higher values lift creatures off their feet.")
    double lift = 0.3D;
    @ConfigDoc(value = "Blocks around you the gust reaches.", impact = "Higher values push a wider ring.")
    double radius = 4D;
    @ConfigDoc(value = "Forward reach of a sprinting sword gust at each level.", impact = "Higher values let a running cut part a crowd earlier.")
    double[] sweepReachByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Minimum facing cosine for a sprinting gust.", impact = "Lower values widen the sweep.")
    double minimumFacing = 0.6D;
    @ConfigDoc(value = "Ticks a running gust dazes struck monsters at each level.", impact = "Higher values interrupt them longer.")
    int[] dazeTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Most vertical speed that still counts as the top of the jump.", impact = "Higher values widen the moment the gust can be thrown.")
    double apexSpeed = 0.12D;
    @ConfigDoc(value = "Most creatures one gust pushes.", impact = "Higher values push bigger crowds.")
    int maxPushed = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
