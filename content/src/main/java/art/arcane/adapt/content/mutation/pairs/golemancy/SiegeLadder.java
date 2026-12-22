package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemPathing;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Architect, third ability: when one of your following or guarding golems cannot reach the mob it
 * fights because the mob stands on a ledge, a pillar or across a gap, the golem raises a temporary ramp of blocks to
 * it, climbs it, and its first hit after the climb lands harder and knocks the mob off. The ramp falls away after the
 * fight.
 */
public final class SiegeLadder extends PairAbility<SiegeLadder.Config> {
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "golemancy-architect-siege-ladder");
  private final Golems.Cooldowns cooldowns = new Golems.Cooldowns();
  private final Map<UUID, GiveUp> givenUp = new ConcurrentHashMap<>();
  private final Map<UUID, SiegeRamp> ramps = new ConcurrentHashMap<>();
  private final Map<UUID, Climb> climbs = new ConcurrentHashMap<>();

  public SiegeLadder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxRiseByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().blockCapByLevel, level)), 2);
    statLore(v, Format.f(byLevel(getConfig().rateByLevel, level), 0), 3);
    statLore(v, Format.pc(byLevel(getConfig().climbBonusByLevel, level), 0), 4);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 5);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (SiegeRamp ramp : List.copyOf(ramps.values())) {
      ramp.cancel();
    }
    ramps.clear();
    climbs.clear();
    givenUp.clear();
    cooldowns.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> scan(player));
      }
    }
  }

  /** Checks each of the player's fighting golems for a target it has been unable to reach. */
  void scan(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    for (GolemHandle golem : Golems.all(player.uuid())) {
      if (onDuty(golem) && golem.body() != GolemBody.FROST && !ramps.containsKey(golem.id())) {
        MobRef body = golem.entity();
        AdaptApi.scheduler().runEntity(body, () -> check(player, golem, level));
      }
    }
  }

  private void check(PlayerRef player, GolemHandle golem, int level) {
    MobRef body = golem.entity();
    LivingRef target = body.target();
    long now = System.currentTimeMillis();
    if (target == null || !target.isValid() || target.isDead() || !target.location().sameWorld(body.location())
        || !cooldowns.ready(golem.id(), now) || gaveUp(golem, target, now)
        || GolemPathing.unreachableMillis(golem, target) < getConfig().unreachableMillis) {
      return;
    }
    Loc from = body.location();
    Loc to = target.location();
    int rise = to.blockY() - from.blockY();
    double flat = Math.hypot(to.x() - from.x(), to.z() - from.z());
    boolean ledge = rise >= getConfig().minRise && rise <= byLevel(getConfig().maxRiseByLevel, level);
    boolean gap = rise < getConfig().minRise && rise >= -1 && flat <= byLevel(getConfig().maxGapByLevel, level) + 1D;
    if ((ledge || gap) && TargetRules.harmable(this, player, target)) {
      fire(player, target, to, false, new Order(golem, target));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Order order = context(Order.class);
    PlayerRef player = use.player();
    if (order == null) {
      return Outcome.MISSED;
    }
    MobRef body = order.golem().entity();
    Loc from = body.location();
    Loc to = order.target().location();
    int level = use.level();
    RampPlan plan = RampPlan.plan(body.world(), from.blockX(), from.blockY(), from.blockZ(), to.blockX(), to.blockY(),
        to.blockZ(), byLevel(getConfig().maxRiseByLevel, level), byLevel(getConfig().maxGapByLevel, level),
        byLevel(getConfig().blockCapByLevel, level), getConfig().maxSearchCells);
    if (plan == null || plan.supports().isEmpty()) {
      giveUp(order.golem(), order.target());
      return Outcome.MISSED;
    }
    long cooldown = byLevel(getConfig().golemCooldownMillisByLevel, level);
    cooldowns.start(order.golem().id(), System.currentTimeMillis(), cooldown);
    HudStatus.cooldown(player, this, cooldown);
    SiegeRamp ramp = new SiegeRamp(this, terrain, player, order.golem(), order.target(), plan, level);
    if (!ramp.start()) {
      return Outcome.MISSED;
    }
    ramps.put(order.golem().id(), ramp);
    return Outcome.QUIET;
  }

  /** The first melee hit of a golem that climbed its ramp to its target lands harder and knocks the target off. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof MobRef body) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Climb climb = climbs.get(body.uuid());
    if (climb == null || !climb.target().equals(victim.uuid()) || body.location().blockY() < climb.standY() - 1) {
      return;
    }
    climbs.remove(body.uuid());
    if (System.currentTimeMillis() > climb.until()) {
      return;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().climbBonusByLevel, climb.level())));
    Vec3 away = victim.location().position().subtract(body.location().position()).withY(0D);
    Vec3 push = away.lengthSquared() < 1.0E-6D ? new Vec3(0D, getConfig().knockLift, 0D)
        : away.normalize().multiply(getConfig().knockSpeed).withY(getConfig().knockLift);
    AdaptApi.scheduler().runEntity(victim, () -> victim.setVelocity(push), 1L);
    cue(victim.location(), new FxCue(GolemancyDeclarations.CUE_SIEGE_LADDER, FxArgs.builder().flag("punch", true)
            .vector("toward", victim.location().position().add(push)).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        climb.owner(), fx -> fx.burst(Particles.CLOUD, 6, 0.3D).sound(Id.minecraft("entity.iron_golem.attack"), 0.9F, 0.8F));
  }

  void climbed(PlayerRef owner, GolemHandle golem, LivingRef target, int standY, int level) {
    climbs.put(golem.entity().uuid(), new Climb(owner, target.uuid(), standY, level,
        System.currentTimeMillis() + getConfig().climbWindowMillis));
  }

  void ended(GolemHandle golem) {
    ramps.remove(golem.id());
  }

  void giveUp(GolemHandle golem, LivingRef target) {
    givenUp.put(golem.id(), new GiveUp(target.uuid(), System.currentTimeMillis() + getConfig().giveUpMillis));
  }

  private boolean gaveUp(GolemHandle golem, LivingRef target, long now) {
    GiveUp given = givenUp.get(golem.id());
    if (given == null) {
      return false;
    }
    if (given.until() < now) {
      givenUp.remove(golem.id(), given);
      return false;
    }
    return given.target().equals(target.uuid());
  }

  BlockStateRef rampState() {
    return AdaptApi.platform().host().items().blockState(Id.parse(getConfig().rampBlock));
  }

  /** Plays a ramp block's cue: rising into place, or falling away when {@code collapse}. */
  void blockCue(PlayerRef owner, BlockRef block, boolean collapse) {
    BlockStateRef state = rampState();
    Id sound = Id.minecraft(collapse ? "block.scaffolding.break" : "block.scaffolding.place");
    cue(block.center(), new FxCue(GolemancyDeclarations.CUE_SIEGE_LADDER, FxArgs.builder().flag("collapse", collapse)
            .id("block", state.type()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner,
        fx -> fx.burst(Particles.blockCrack(state), 3, 0.3D).sound(sound, 0.7F, collapse ? 0.9F : 1.1F));
  }

  private static boolean onDuty(GolemHandle handle) {
    return handle.state().mode() == GolemMode.FOLLOW || Golems.runs(handle, GolemCoreType.GUARDIAN);
  }

  private record Order(GolemHandle golem, LivingRef target) {
  }

  private record GiveUp(UUID target, long until) {
  }

  private record Climb(PlayerRef owner, UUID target, int standY, int level, long until) {
  }

  @ConfigDescription("Following and guarding golems build a temporary ramp to a mob they cannot reach on a ledge or across a gap, then climb it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks of height a ramp climbs at levels 1, 2 and 3.", impact = "Higher values reach taller perches.")
    int[] maxRiseByLevel = {6, 9, 12};
    @ConfigDoc(value = "Widest gap or water a bridge crosses at levels 1, 2 and 3, in blocks.", impact = "Higher values cross wider gaps.")
    int[] maxGapByLevel = {6, 9, 12};
    @ConfigDoc(value = "Ramp blocks laid per second at levels 1, 2 and 3.", impact = "Higher values raise ramps faster.")
    double[] rateByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most blocks in one ramp at levels 1, 2 and 3.", impact = "Higher values allow longer ramps.")
    int[] blockCapByLevel = {32, 48, 64};
    @ConfigDoc(value = "Extra damage of the first hit after the climb at levels 1, 2 and 3. 0.5 is 50% more.", impact = "Higher values hit harder.")
    double[] climbBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Time each golem waits between two ramps at levels 1, 2 and 3, in milliseconds.", impact = "Lower values build more often.")
    long[] golemCooldownMillisByLevel = {8_000L, 6_000L, 4_000L};
    @ConfigDoc(value = "How long the golem's path to its target must fail before it builds, in milliseconds.", impact = "Lower values build sooner.")
    long unreachableMillis = 2_000L;
    @ConfigDoc(value = "Blocks above the golem's footing a target must stand to count as on a perch.", impact = "Higher values leave low ledges to the golem's own pathing.")
    int minRise = 2;
    @ConfigDoc(value = "Ticks a ramp stays after its fight ends.", impact = "Higher values leave the ramp longer.")
    int fadeTicks = 200;
    @ConfigDoc(value = "Ticks between two ramp blocks falling away, top first.", impact = "Higher values collapse the ramp slower.")
    int collapseStaggerTicks = 2;
    @ConfigDoc(value = "How long a golem leaves a target alone after a ramp to it was refused, in milliseconds.", impact = "Higher values give up for longer.")
    long giveUpMillis = 10_000L;
    @ConfigDoc(value = "How long after the ramp is done the climb bonus waits for the first hit, in milliseconds.", impact = "Higher values keep the bonus longer.")
    long climbWindowMillis = 10_000L;
    @ConfigDoc(value = "Speed the bonus hit knocks the target away with.", impact = "Higher values throw it farther off its perch.")
    double knockSpeed = 0.9D;
    @ConfigDoc(value = "Upward speed the bonus hit gives the target.", impact = "Higher values lift it more.")
    double knockLift = 0.35D;
    @ConfigDoc(value = "Most cells the route search looks at.", impact = "Higher values find routes around more obstacles at more cost.")
    int maxSearchCells = 2_048;
    @ConfigDoc(value = "Block a ramp is built of. A block without gravity, so a broken ramp never falls as items.", impact = "Changes how ramps look.")
    String rampBlock = "minecraft:bamboo_mosaic";

  }
}
