package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Golemancy leading Kinetics, first ability: your own golem works as a slime block for you. Landing on it or right
 * beside it bounces you back up with no fall damage, and a mace smash from that bounce counts part of the arc as fall.
 */
public final class GolemSpringboard extends PairAbility<GolemSpringboard.Config> {
  private final Map<UUID, Arc> arcs = playerState();

  public GolemSpringboard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bounceByLevel, level), 2), 1);
    statLore(v, Format.pc(byLevel(getConfig().arcByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || player.isSneaking() || springboard(player) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Arc arc = arcs.remove(player.uuid());
    if (arc == null || System.currentTimeMillis() > arc.until()) {
      return;
    }
    player.setFallDistance((float) (player.fallDistance() + arc.fall()));
    if (!e.originalResult() && e.result() == UseResult.DEFAULT && player.fallDistance() >= getConfig().smashFall) {
      e.setResult(UseResult.ALLOW);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    GolemHandle golem = springboard(player);
    if (e == null || golem == null) {
      return Outcome.MISSED;
    }
    double fall = Math.max(player.fallDistance(), e.damage() + 3D);
    double height = Math.min(getConfig().maxBounceHeight, fall * byLevel(getConfig().bounceByLevel, use.level()));
    e.setCancelled(true);
    arcs.put(player.uuid(), new Arc(height * byLevel(getConfig().arcByLevel, use.level()),
        System.currentTimeMillis() + getConfig().arcMillis));
    MotionPort motion = MotionLedger.port();
    if (motion.available()) {
      player.setFallDistance(0F);
      motion.grant(player, GolemancyDeclarations.KERNEL_SPRINGBOARD, new MotionTuning(use.level(), Map.of("bounce",
          Math.min(getConfig().maxBounceSpeed, Math.sqrt(2D * getConfig().gravity * height)))));
      motion.charge(player, GolemancyDeclarations.KERNEL_SPRINGBOARD, 1, 0);
      cue(golem.entity(), FxCue.of(GolemancyDeclarations.CUE_SQUASH), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter emitter) -> emitter.burst(Particles.ITEM_SLIME, 8, 0.5D));
      return Outcome.INSTANT;
    }
    Vec3 velocity = player.velocity();
    player.setVelocity(new Vec3(velocity.x(), Math.min(getConfig().maxBounceSpeed, Math.sqrt(2D * getConfig().gravity * height)),
        velocity.z()));
    player.setFallDistance(0F);
    cue(player.location(), FxCue.of(GolemancyDeclarations.CUE_SPRINGBOARD), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.ITEM_SLIME, 8, 0.5D));
    return Outcome.INSTANT;
  }

  /**
   * The player's own golem the player came down on or right beside, or null. Players pass through mobs, so the fall
   * ends on the floor at the golem's feet: any height from its feet to just over its head counts.
   */
  private @Nullable GolemHandle springboard(PlayerRef player) {
    return landedOn(player, getConfig().searchRadius, getConfig().topMargin, getConfig().edgeMargin);
  }

  /**
   * The player's own awake golem within {@code searchRadius} the player's feet came down on or beside: from
   * {@code topMargin} under its feet to {@code topMargin} over its head, and no farther than {@code edgeMargin} past its
   * edge. Null for none.
   */
  public static @Nullable GolemHandle landedOn(PlayerRef player, double searchRadius, double topMargin, double edgeMargin) {
    Loc feet = player.location();
    for (GolemHandle golem : Golems.near(player, searchRadius, (GolemHandle h) -> true)) {
      MobRef body = golem.entity();
      Loc at = body.location();
      double top = at.y() + body.height();
      double dx = feet.x() - at.x();
      double dz = feet.z() - at.z();
      double reach = body.width() * 0.5D + edgeMargin;
      if (feet.y() >= at.y() - topMargin && feet.y() <= top + topMargin && dx * dx + dz * dz <= reach * reach) {
        return golem;
      }
    }
    return null;
  }

  private record Arc(double fall, long until) {
  }

  @ConfigDescription("Your own golems bounce you like a slime block when you land on or beside them, and a mace smash from the bounce counts the arc as fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bounce height as a multiple of the fall at levels 1, 2 and 3.", impact = "Higher values bounce you higher.")
    double[] bounceByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Share of the bounce height a mace smash counts as fall at levels 1, 2 and 3.", impact = "Higher values make bounce smashes hit harder.")
    double[] arcByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Highest bounce, in blocks.", impact = "Higher values allow taller bounces.")
    double maxBounceHeight = 24D;
    @ConfigDoc(value = "Highest upward speed a bounce gives.", impact = "Higher values allow faster launches.")
    double maxBounceSpeed = 2.2D;
    @ConfigDoc(value = "Downward speed gained per tick in a fall, used to turn a height into a launch speed.", impact = "Higher values launch harder for the same height.")
    double gravity = 0.08D;
    @ConfigDoc(value = "How long after a bounce a mace smash still counts the arc, in milliseconds.", impact = "Higher values give more time to swing.")
    long arcMillis = 4_000L;
    @ConfigDoc(value = "Fall distance from which a smash counts as a mace smash.", impact = "Lower values let short bounces smash.")
    double smashFall = 1.5D;
    @ConfigDoc(value = "Blocks around you searched for your golem.", impact = "Higher values find taller golems.")
    double searchRadius = 4D;
    @ConfigDoc(value = "How far over the golem's head or under its feet your feet may be, in blocks.", impact = "Higher values forgive late landings.")
    double topMargin = 0.6D;
    @ConfigDoc(value = "How far past the golem's edge a landing still counts, in blocks.", impact = "Higher values bounce landings farther from the golem.")
    double edgeMargin = 1.5D;
  }
}
