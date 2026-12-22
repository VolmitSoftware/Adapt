package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.world.RayHit;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Stealth leading Agility, first ability: latched to a wall under Skyrunner, mobs cannot see you for a while and the
 * creature under your crosshair is marked when a Pounce Strike would kill it. A wall jump at a creature in range dives
 * onto it in one arc and lands a Pounce Strike, or a Death Mark opening while Pounce Strike cools down.
 */
public final class Gargoyle extends PairAbility<Gargoyle.Config> {
  private static final double CHEST = 0.9D;
  private final Map<UUID, Long> latchedAt = playerState();
  private final Map<UUID, Long> lastLatched = playerState();
  private final Map<UUID, Long> spent = playerState();
  private final Map<UUID, Sigil> sigils = playerState();
  private final Map<UUID, UUID> diving = playerState();
  private final ViewerGlows glows = new ViewerGlows("stealth_gargoyle", 145);
  private Subscription claim = Subscription.NONE;
  private Subscription concealment = Subscription.NONE;
  private Subscription detection = Subscription.NONE;

  public Gargoyle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_wall"));
    requires(Skyrunner.ID);
    setInterval(250L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().veilMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().diveRangeByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    claim = Skyrunner.claimWallJump(getId(), this::dive);
    concealment = StealthCore.concealment(getId(), this::concealed);
    detection = StealthCore.contributeDetection(getId(), (PlayerRef player, MobRef mob) -> veiled(player) ? 0D : 1D);
    Skyrunner.yieldLatch(getId(), this::yields);
  }

  @Override
  public void unregister() {
    claim.cancel();
    concealment.cancel();
    detection.cancel();
    Skyrunner.yieldLatch(getId(), null);
    glows.close();
    latchedAt.clear();
    lastLatched.clear();
    spent.clear();
    sigils.clear();
    diving.clear();
    super.unregister();
  }

  private static boolean latched(PlayerRef player) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    return sky != null && sky.latch.latched(player.uuid());
  }

  /** Notes that the player is latched now; the first note of a latch dusts the player's arms. */
  private void touch(PlayerRef player) {
    long now = AdaptApi.clock().millis();
    lastLatched.put(player.uuid(), now);
    if (latchedAt.putIfAbsent(player.uuid(), now) == null) {
      cue(player.location(), new FxCue(StealthDeclarations.cue("gargoyle"), FxArgs.builder()
              .number("phase", 0D).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.burst(Particles.CLOUD, 2, 0.2D));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    if (latched(player)) {
      touch(player);
      return;
    }
    Long last = lastLatched.get(player.uuid());
    if (last != null && AdaptApi.clock().millis() - last > getConfig().releaseGraceMillis) {
      lastLatched.remove(player.uuid());
      latchedAt.remove(player.uuid());
    }
  }

  /** The mob veil: while the latch lasts, up to the level's time, and a short grace after letting go. */
  private boolean veiled(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || spent.containsKey(player.uuid())) {
      return false;
    }
    if (latched(player)) {
      touch(player);
    }
    Long since = latchedAt.get(player.uuid());
    Long last = lastLatched.get(player.uuid());
    long now = AdaptApi.clock().millis();
    return since != null && last != null && now - last <= getConfig().releaseGraceMillis
        && now - since < byLevel(getConfig().veilMillisByLevel, level);
  }

  /** While veiled, an upright or sprinting stance counts as sneaking, for mobs only. */
  private StealthCore.@Nullable Conceal concealed(PlayerRef player) {
    return veiled(player) ? new StealthCore.Conceal(true, true, 1D, 0D, true) : null;
  }

  /** Once the veil time is up the latch gives way to Skyrunner's normal slide and stays spent until the player lands. */
  private boolean yields(PlayerRef player) {
    int level = getActiveLevel(player);
    UUID id = player.uuid();
    if (level <= 0) {
      return false;
    }
    if (player.isOnGround()) {
      spent.remove(id);
      latchedAt.remove(id);
      return false;
    }
    if (spent.containsKey(id)) {
      return true;
    }
    if (!latched(player)) {
      return false;
    }
    touch(player);
    if (AdaptApi.clock().millis() - latchedAt.get(id) >= byLevel(getConfig().veilMillisByLevel, level)) {
      spent.put(id, AdaptApi.clock().millis());
      return true;
    }
    return false;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> scan(player));
      }
    }
  }

  /** Marks the creature under the crosshair when a Pounce Strike would kill it; nothing while not latched. */
  void scan(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !latched(player)) {
      clearSigil(player);
      return;
    }
    touch(player);
    LivingRef target = aim(player, byLevel(getConfig().diveRangeByLevel, level));
    PounceStrike pounce = pounce();
    if (!(target instanceof MobRef) || pounce == null || !pounce.wouldKill(player, target)) {
      clearSigil(player);
      return;
    }
    Sigil current = sigils.get(player.uuid());
    if (current != null && current.target().equals(target.uuid()) && current.fx().active()) {
      return;
    }
    clearSigil(player);
    FxAttach fx = Fx.attachOwn(this, player, new FxCue(StealthDeclarations.cue("death_mark_sigil"), FxArgs.builder()
        .entity("target", target.uuid()).number("height", target.height()).build()), FxKind.AESTHETIC);
    sigils.put(player.uuid(), new Sigil(target.uuid(), fx));
    if (!fx.active()) {
      glows.show(player, Map.of(target.uuid(), target), GlowColor.GRAY);
    }
  }

  /** The creature the sigil is on for the player, or null; read by the tests. */
  @Nullable UUID sigilTarget(UUID player) {
    Sigil sigil = sigils.get(player);
    return sigil == null ? null : sigil.target();
  }

  private void clearSigil(PlayerRef player) {
    Sigil sigil = sigils.remove(player.uuid());
    if (sigil != null) {
      sigil.fx().end();
      glows.clear(player);
    }
  }

  private @Nullable PounceStrike pounce() {
    return PairAbility.owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.THIRD)), PounceStrike.class);
  }

  /** The creature the player looks at within {@code range} that they may harm, or null. */
  private @Nullable LivingRef aim(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    RayHit hit = eye.world().rayTrace(eye.position(), eye.direction().normalize(), range, false, getConfig().aimRadius,
        (EntityRef candidate) -> candidate instanceof LivingRef living && !living.uuid().equals(player.uuid())
            && !living.isDead());
    if (hit == null || !(hit.entity() instanceof LivingRef target) || !TargetRules.harmable(this, player, target)) {
      return null;
    }
    return target;
  }

  /** The wall jump of a player who just let go of a latch: a creature in range turns it into a dive. */
  private boolean dive(PlayerRef player) {
    int level = getActiveLevel(player);
    Long last = lastLatched.get(player.uuid());
    if (level <= 0 || last == null || AdaptApi.clock().millis() - last > getConfig().releaseGraceMillis) {
      return false;
    }
    LivingRef target = aim(player, byLevel(getConfig().diveRangeByLevel, level));
    return target != null && fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    Loc from = player.location();
    Vec3 start = from.position();
    Vec3 end = target.location().position();
    double distance = end.subtract(start).length();
    if (distance > byLevel(config.diveRangeByLevel, use.level()) + 1D
        || RiftBlink.admitPredicted(this, player, from, target.location()) == null) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.max(config.minTicks, Math.min(config.maxTicks, Math.ceil(distance / config.blocksPerTick)));
    Vec3[] path = arc(start, end, ticks, distance * config.arcRise);
    if (!clear(from.world(), start, path)) {
      return Outcome.MISSED;
    }
    boolean person = target instanceof PlayerRef;
    int delay = person ? config.playerCueTicks : 0;
    diving.put(player.uuid(), target.uuid());
    FallGuard.arm(player, this, config.fallTokenMillis, false);
    PounceStrike pounce = pounce();
    if (pounce != null && !person) {
      pounce.dive(player, target, config.fallTokenMillis);
    }
    cue(from, new FxCue(StealthDeclarations.cue("gargoyle"), FxArgs.builder()
            .number("phase", person ? 3D : 1D).vector("to", end).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.CLOUD, 4, 0.25D).sound(Sounds.ENTITY_PHANTOM_FLAP, 0.5F, 0.7F));
    for (int tick = 1; tick <= ticks; tick++) {
      int step = tick;
      AdaptApi.scheduler().runEntity(player, () -> step(player, target, path, step), delay + tick);
    }
    addStat(player, "stealth.gargoyle.dives", 1);
    return Outcome.QUIET;
  }

  /** The scripted arc from {@code start} to {@code end} in {@code ticks} steps, rising {@code rise} at its middle. */
  static Vec3[] arc(Vec3 start, Vec3 end, int ticks, double rise) {
    Vec3[] path = new Vec3[ticks + 1];
    for (int tick = 0; tick <= ticks; tick++) {
      double share = tick / (double) ticks;
      path[tick] = start.add(end.subtract(start).multiply(share)).add(0D, rise * 4D * share * (1D - share), 0D);
    }
    return path;
  }

  /** Whether no block, fluid or border stands between the arc's points. */
  private static boolean clear(WorldRef world, Vec3 start, Vec3[] path) {
    Vec3 previous = start;
    for (Vec3 point : path) {
      Vec3 way = point.subtract(previous);
      if (way.lengthSquared() > 1.0E-6D && world.rayTraceBlock(previous.add(0D, CHEST, 0D), way.normalize(),
          way.length(), true) != null) {
        return false;
      }
      previous = point;
    }
    return true;
  }

  /** One tick of the dive: the velocity that reaches the next point of the arc, or the landing when in reach. */
  private void step(PlayerRef player, LivingRef target, Vec3[] path, int tick) {
    UUID id = player.uuid();
    if (!diving.containsKey(id)) {
      return;
    }
    if (!player.isOnline() || player.isDead() || !target.isValid() || target.isDead()) {
      diving.remove(id);
      return;
    }
    Vec3 here = player.location().position();
    Config config = getConfig();
    if (here.distance(target.location().position()) <= config.landReach) {
      land(player, target);
      return;
    }
    if (tick >= path.length - 1) {
      diving.remove(id);
      return;
    }
    Vec3 way = path[tick].subtract(here);
    if (way.length() > config.maxStep) {
      way = way.normalize().multiply(config.maxStep);
    }
    if (way.lengthSquared() > 1.0E-6D && player.location().world().rayTraceBlock(here.add(0D, CHEST, 0D),
        way.normalize(), way.length() + config.probeMargin, true) != null) {
      diving.remove(id);
      player.setVelocity(Vec3.ZERO);
      return;
    }
    player.setVelocity(way);
  }

  private void land(PlayerRef player, LivingRef target) {
    diving.remove(player.uuid());
    player.setVelocity(Vec3.ZERO);
    cue(target.location(), new FxCue(StealthDeclarations.cue("gargoyle"), FxArgs.builder().number("phase", 2D).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .burst(Particles.CLOUD, 3, 0.2D).sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.5F, 0.6F));
    if (target instanceof PlayerRef || TargetRules.claimed(target)) {
      return;
    }
    PounceStrike pounce = pounce();
    if (pounce != null && pounce.strike(player, target)) {
      Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
      if (sky != null && (target.isDead() || target.health() <= 0D)) {
        sky.refundCharge(player);
      }
      return;
    }
    DeathMark mark = PairAbility.owned(DeathMark.ID, DeathMark.class);
    if (mark != null && mark.getActiveLevel(player) > 0) {
      mark.open(player, target, getConfig().openingMillis);
    }
  }

  private record Sigil(UUID target, FxAttach fx) {
  }

  @ConfigDescription("Latched to a wall, mobs cannot see you for a while and creatures a Pounce Strike would kill are marked; a wall jump at one dives onto it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long mobs cannot see you for one latch at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let you wait longer on a wall.")
    long[] veilMillisByLevel = {6_000L, 9_000L, 12_000L};
    @ConfigDoc(value = "Farthest creature a dive reaches and the sigil marks at levels 1, 2 and 3, in blocks.", impact = "Higher values dive from farther away.")
    double[] diveRangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "How long fall damage is cancelled for the dive's landing, in milliseconds.", impact = "Higher values forgive longer dives.")
    long fallTokenMillis = 3_000L;
    @ConfigDoc(value = "Ticks of warning before a dive at a player launches.", impact = "Higher values give the player more time to react.")
    int playerCueTicks = 10;
    @ConfigDoc(value = "How long after letting go of the wall a jump still counts as a dive, in milliseconds.", impact = "Higher values forgive a late jump.")
    long releaseGraceMillis = 600L;
    @ConfigDoc(value = "How long a Death Mark opening from a dive lasts, in milliseconds.", impact = "Higher values give more time to swing.")
    long openingMillis = 3_000L;
    @ConfigDoc(value = "Blocks the dive covers each tick.", impact = "Higher values make faster dives.")
    double blocksPerTick = 1.6D;
    @ConfigDoc(value = "Fewest ticks a dive takes.", impact = "Higher values slow short dives.")
    int minTicks = 4;
    @ConfigDoc(value = "Most ticks a dive takes.", impact = "Higher values allow longer dives.")
    int maxTicks = 12;
    @ConfigDoc(value = "How high the arc rises at its middle, as a share of the distance.", impact = "Higher values make a steeper arc.")
    double arcRise = 0.12D;
    @ConfigDoc(value = "Most blocks the dive moves in one tick.", impact = "Higher values correct harder toward the arc.")
    double maxStep = 3D;
    @ConfigDoc(value = "Distance from the creature at which the dive lands, in blocks.", impact = "Higher values land from farther out.")
    double landReach = 2D;
    @ConfigDoc(value = "Extra distance checked ahead for blocks each tick, in blocks.", impact = "Higher values stop the dive sooner at walls.")
    double probeMargin = 0.4D;
    @ConfigDoc(value = "Width of the look ray that finds the creature, in blocks.", impact = "Higher values make aiming easier.")
    double aimRadius = 0.3D;
  }
}
