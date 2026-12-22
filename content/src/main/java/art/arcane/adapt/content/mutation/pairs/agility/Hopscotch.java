package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Kinetics, second ability: an air dash that runs into a creature bounces off it. The creature is
 * blasted away and the runner springs back up with a dash charge refilled, so a pack becomes stepping stones. Each
 * creature counts once per airtime and a few bounces fit in one airtime.
 */
public final class Hopscotch extends PairAbility<Hopscotch.Config> {
  private static final Id CUE = Id.adapt("agility/hopscotch");
  private static final Id KEY_BOUNCES = Id.adapt("agility/hopscotch/bounces");
  private static final Id KEY_CREATURES = Id.adapt("agility/hopscotch/creatures");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);

  public Hopscotch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().knockBlocksByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().bouncesByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onDash(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    int most = byLevel(getConfig().bouncesByLevel, level);
    PathSweep.followAll(player, getConfig().sweepTicks, getConfig().reach, 1, () -> !player.isOnGround(),
        (LivingRef target) -> bounce(player, target, most));
  }

  private boolean bounce(PlayerRef player, LivingRef target, int most) {
    boolean other = target instanceof PlayerRef;
    if ((!other && TargetRules.claimed(target)) || getActiveDamageLevel(player, target) <= 0
        || !TargetRules.harmable(this, player, target)
        || AgilityMoves.Airtime.count(player, KEY_BOUNCES) >= most
        || !AgilityMoves.Airtime.first(player, KEY_CREATURES, target.uuid())) {
      return false;
    }
    return fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target)
        || !AgilityMoves.Airtime.take(player, KEY_BOUNCES, byLevel(getConfig().bouncesByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    boolean other = target instanceof PlayerRef;
    double damage = byLevel(c.damageByLevel, use.level()) * (other ? c.playerShare : 1D);
    double blocks = other ? c.playerKnockBlocks : byLevel(c.knockBlocksByLevel, use.level());
    Vec3 away = target.location().position().subtract(player.location().position()).withY(0D);
    Vec3 out = away.lengthSquared() <= 1.0E-4D ? player.location().direction().withY(0D) : away;
    Vec3 flat = out.lengthSquared() <= 1.0E-4D ? new Vec3(0D, 0D, 1D) : out.normalize();
    target.damage(damage, player);
    Vec3 blast = new Vec3(flat.x() * blocks * c.speedPerBlock, c.targetLift, flat.z() * blocks * c.speedPerBlock);
    if (target instanceof PlayerRef victim) {
      MotionPush.velocity(victim, blast);
    } else {
      target.setVelocity(blast);
    }
    double back = c.reboundBlocks * c.speedPerBlock;
    MotionPush.velocity(player, new Vec3(-flat.x() * back, c.reboundLift, -flat.z() * back));
    player.setFallDistance(0F);
    AgilityMoves.refundAirCharges(player, 1);
    addStat(player, "agility.hopscotch.bounces", 1);
    Loc at = target.location();
    cue(at, new FxCue(CUE, FxArgs.builder().number("dx", flat.x()).number("dz", flat.z()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.POOF, 8, 0D, 1D, 0D, 0.4D, 0.05D)
            .chord(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.6F, 1.3F, Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.7F, 0.8F));
    return Outcome.QUIET;
  }

  @ConfigDescription("An air dash into a creature blasts it away and bounces you up with a dash charge refilled.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage the creature takes at levels 1, 2 and 3.", impact = "Higher values hurt each bounce more.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Blocks the creature is thrown at levels 1, 2 and 3.", impact = "Higher values scatter a pack farther.")
    double[] knockBlocksByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Bounces one airtime allows at levels 1, 2 and 3.", impact = "Higher values chain more creatures before landing.")
    int[] bouncesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Share of the damage another player takes.", impact = "Higher values hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Blocks another player is thrown.", impact = "Higher values throw players farther.")
    double playerKnockBlocks = 2D;
    @ConfigDoc(value = "Blocks you spring back from the creature.", impact = "Higher values rebound farther.")
    double reboundBlocks = 3D;
    @ConfigDoc(value = "Upward speed of your rebound, in blocks per tick.", impact = "Higher values spring higher.")
    double reboundLift = 0.5D;
    @ConfigDoc(value = "Upward speed given to the creature, in blocks per tick.", impact = "Higher values lift creatures higher.")
    double targetLift = 0.3D;
    @ConfigDoc(value = "Horizontal speed per block of throw, in blocks per tick.", impact = "Higher values travel farther for the same block count.")
    double speedPerBlock = 0.12D;
    @ConfigDoc(value = "Ticks after the dash a creature can still be hit.", impact = "Higher values catch creatures further along the dash.")
    int sweepTicks = 10;
    @ConfigDoc(value = "How close a creature must come to be bounced off, in blocks.", impact = "Higher values bounce off wider.")
    double reach = 1.4D;
  }
}
