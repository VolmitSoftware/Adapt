package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Axes leading Agility, first ability: a dash that lands with an axe in hand becomes a forward smash. The faster the
 * player was moving, the harder it hits; every creature struck is thrown down the run while the player keeps going.
 */
public final class MomentumSmash extends PairAbility<MomentumSmash.Config> {
  private static final Id DASHES = Id.adapt("axes/pair/momentum_smash");
  private static final Id SPEED = Id.minecraft("speed");
  private static final ThreadLocal<Boolean> HALVED = new ThreadLocal<>();
  private final Map<UUID, Run> runs = new ConcurrentHashMap<>();
  private final AxeSmash smasher = new AxeSmash(this, (PlayerRef player, List<LivingRef> hits) -> {
  });

  public MomentumSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    AxesAgilityInput.join(this);
    AgilityDash.onDash(DASHES, this::dashed);
  }

  @Override
  public void unregister() {
    AxesAgilityInput.leave(this);
    runs.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().throwBlocksByLevel, level), 0), 3);
  }

  /** The landing at sprint speed halves the cooldown it starts; read once, right after the run that set it. */
  @Override
  public long cooldownMillis(int level) {
    long full = super.cooldownMillis(level);
    Boolean halved = HALVED.get();
    HALVED.remove();
    return Boolean.TRUE.equals(halved) ? full / 2L : full;
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (getActiveLevel(player) <= 0 || !AxesAgilityInput.holdsAxe(player)) {
      return;
    }
    runs.put(player.uuid(), new Run(start.direction(), start.tick() + getConfig().landingWindowTicks, null));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Run run = runs.isEmpty() ? null : runs.get(player.uuid());
    if (run == null) {
      return;
    }
    if (AdaptApi.clock().tick() > run.until()) {
      runs.remove(player.uuid());
      return;
    }
    Vec3 step = e.to() == null ? Vec3.ZERO : e.to().position().subtract(e.from().position()).withY(0);
    if (!player.isOnGround()) {
      runs.put(player.uuid(), new Run(run.direction(), run.until(), step));
      return;
    }
    runs.remove(player.uuid());
    if (!AxesAgilityInput.holdsAxe(player)) {
      return;
    }
    Vec3 before = run.lastStep() == null ? step : run.lastStep();
    fire(player, null, player.location(), false, new Landing(forward(run.direction(), before, player), before));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    if (landing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Config config = getConfig();
    Loc center = player.location();
    double depth = byLevel(config.coneDepthByLevel, level);
    boolean ignorePassive = preferenceEnabled(player, AxePreferences.IGNORE_PASSIVE);
    Set<UUID> inCone = AxeSmash.collectCandidates(this, player, center, depth, ignorePassive).stream()
        .filter((LivingRef target) -> inCone(center, landing.forward(), target, depth, config.coneDegrees)
            && TargetRules.harmable(this, player, target))
        .map(LivingRef::uuid).collect(Collectors.toSet());
    if (inCone.isEmpty()) {
      return Outcome.MISSED;
    }
    double speed = Math.min(landing.step().length(), config.sprintSpeed * config.speedCapOfSprint);
    double bonus = byLevel(config.bonusByLevel, level) * momentum(speed);
    double damage = byLevel(config.damageByLevel, level);
    double force = byLevel(config.throwBlocksByLevel, level) * config.velocityPerBlock;
    Predicate<LivingRef> creatures = (LivingRef target) -> !(target instanceof PlayerRef) && inCone.contains(target.uuid());
    Predicate<LivingRef> players = (LivingRef target) -> target instanceof PlayerRef && inCone.contains(target.uuid());
    double top = damage * (1D + bonus);
    double playerTop = damage * (1D + Math.min(bonus, config.playerBonusCap));
    smasher.smash(player, center, depth, top, top * config.edgeRatio, force, ignorePassive,
        (ShockSpec ring) -> ring.cone(landing.forward(), config.coneDegrees), creatures,
        (List<LivingRef> hits) -> throwAlong(landing.forward(), force, hits));
    smasher.applyImpact(player, center, depth, playerTop, playerTop * config.edgeRatio, force, ignorePassive, players,
        (List<LivingRef> hits) -> throwAlong(landing.forward(), force, hits));
    player.setVelocity(new Vec3(landing.step().x(), player.velocity().y(), landing.step().z()));
    player.addEffect(EffectInstance.of(SPEED, (int) (byLevel(config.speedSecondsByLevel, level) * 20D), 0));
    show(player, center, landing.forward(), depth, momentum(speed));
    HALVED.set(config.halveCooldownAtSprint && speed >= config.sprintSpeed);
    return Outcome.QUIET;
  }

  /** 0 at walking speed, rising in a line to 1 at sprint speed and above. */
  private double momentum(double speed) {
    Config config = getConfig();
    double span = Math.max(1.0E-6D, config.sprintSpeed - config.walkSpeed);
    return Math.max(0D, Math.min(1D, (speed - config.walkSpeed) / span));
  }

  private void throwAlong(Vec3 forward, double force, List<LivingRef> hits) {
    for (LivingRef target : hits) {
      if (!target.isValid() || target.isDead()) {
        continue;
      }
      double resist = target.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)
          ? Math.max(0D, Math.min(1D, target.attributeValue(Attributes.KNOCKBACK_RESISTANCE))) : 0D;
      target.setVelocity(forward.multiply(force).add(0D, getConfig().lift, 0D).multiply(1D - resist));
    }
  }

  private void show(PlayerRef player, Loc center, Vec3 forward, double depth, double momentum) {
    FxArgs args = FxArgs.builder().vector("direction", forward).number("depth", depth)
        .number("degrees", getConfig().coneDegrees).number("momentum", momentum).build();
    AxesKit.cue(this, center, AxesDeclarations.CUE_MOMENTUM_SMASH, args, FxPriority.COMBAT, player, () -> {
      GearRigs.slash(this, center.add(0D, 0.3D, 0D), Vec3.UP, forward, depth, getConfig().coneDegrees, 20D,
          GearRigs.ground(center, GearRigs.DUST), 8, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
      GearRigs.streak(this, center.add(0D, 1D, 0D), center.add(0D, 1D, 0D).position().subtract(forward.multiply(2.5D)),
          GearRigs.CLOUD, 0.06D, 6, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
      AxesKit.plainSound(this, center, player, Id.minecraft("item.mace.smash_ground"), 0.9F, 0.7F);
      AxesKit.plainSound(this, center, player, Id.minecraft("entity.breeze.wind_burst"), 0.6F, 1.0F);
    });
  }

  /** Whether {@code target} stands within {@code depth} of {@code center} and {@code degrees} wide round {@code forward}. */
  static boolean inCone(Loc center, Vec3 forward, LivingRef target, double depth, double degrees) {
    Vec3 offset = target.location().position().subtract(center.position()).withY(0);
    double distance = offset.length();
    if (distance > depth) {
      return false;
    }
    if (distance < 1.0E-3D) {
      return true;
    }
    return offset.multiply(1D / distance).dot(forward) >= Math.cos(Math.toRadians(degrees / 2D));
  }

  private static Vec3 forward(Vec3 dash, Vec3 step, PlayerRef player) {
    if (step.lengthSquared() > 1.0E-6D) {
      return step.normalize();
    }
    if (dash.withY(0).lengthSquared() > 1.0E-6D) {
      return dash.withY(0).normalize();
    }
    Vec3 look = player.location().direction().withY(0);
    return look.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : look.normalize();
  }

  /** A dash being watched for its landing; {@code lastStep} is the last airborne move, per tick. */
  private record Run(Vec3 direction, long until, Vec3 lastStep) {
  }

  private record Landing(Vec3 forward, Vec3 step) {
  }

  @ConfigDescription("Land a dash with an axe in hand and it becomes a forward smash that throws everything down your run.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Smash damage at your feet at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {5D, 7D, 9D};
    @ConfigDoc(value = "Share of the damage left at the far edge of the cone.", impact = "Higher values hit the far edge harder.")
    double edgeRatio = 0.4D;
    @ConfigDoc(value = "How far the cone reaches in blocks at levels 1, 2 and 3.", impact = "Higher values reach farther.")
    double[] coneDepthByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Width of the forward cone in degrees.", impact = "Higher values hit more to the sides.")
    double coneDegrees = 120D;
    @ConfigDoc(value = "Extra damage at sprint speed or faster at levels 1, 2 and 3.", impact = "Higher values reward fast landings more.")
    double[] bonusByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Most extra damage a player target takes from speed.", impact = "Higher values make the smash stronger in PvP.")
    double playerBonusCap = 0.25D;
    @ConfigDoc(value = "Walking speed in blocks per tick, where the speed bonus starts.", impact = "Lower values start the bonus sooner.")
    double walkSpeed = 0.216D;
    @ConfigDoc(value = "Sprinting speed in blocks per tick, where the full bonus and the shorter cooldown start.", impact = "Lower values reach both sooner.")
    double sprintSpeed = 0.281D;
    @ConfigDoc(value = "Fastest speed sampled, as a multiple of sprinting speed.", impact = "Speeds above it count as this speed.")
    double speedCapOfSprint = 2D;
    @ConfigDoc(value = "Blocks struck creatures are thrown along your run at levels 1, 2 and 3.", impact = "Higher values throw them farther.")
    double[] throwBlocksByLevel = {5D, 7D, 9D};
    @ConfigDoc(value = "Launch speed per block of throw, in blocks per tick.", impact = "Raise it if creatures land short.")
    double velocityPerBlock = 0.12D;
    @ConfigDoc(value = "Upward speed given to thrown creatures.", impact = "Higher values throw them higher.")
    double lift = 0.35D;
    @ConfigDoc(value = "Seconds of Speed I after the smash at levels 1, 2 and 3.", impact = "Higher values keep you running longer.")
    double[] speedSecondsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Halve the cooldown when you land at sprint speed or faster.", impact = "Off keeps the full cooldown.")
    boolean halveCooldownAtSprint = true;
    @ConfigDoc(value = "Ticks after a dash starts in which a landing still smashes.", impact = "Higher values allow longer dashes.")
    int landingWindowTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 7_000L, 6_000L};
    }
  }
}
