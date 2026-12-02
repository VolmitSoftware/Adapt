package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.axe.AxeMotion;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Axes leading Agility, second ability: a thrown axe that sticks in a block pulls you to it like an Air Dash. */
public final class HatchetTether extends PairAbility<HatchetTether.Config> {
  private static final Id MODDED_HIT = Id.adapt("axes/pair/hatchet_tether");
  private static final int ANCHOR_TICKS = 100;
  private static final int ROPE_REFRESH_TICKS = 3;
  private final Map<UUID, Anchor> anchors = new ConcurrentHashMap<>();

  private record Anchor(UUID axe, Loc at, FxAttach rope) {
  }

  public HatchetTether(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    AxeThrow.onModdedHit(MODDED_HIT, this::anchored);
    MotionLedger.port().onAct(AxesDeclarations.KERNEL_HATCHET_TETHER, this::pulled);
  }

  /** Keeps the rope's far end on the stuck axe while the player moves. */
  private void tighten(PlayerRef player, FxAttach rope) {
    Anchor anchor = anchors.get(player.uuid());
    if (anchor == null || anchor.rope() != rope || !rope.active() || !player.isOnline()) {
      return;
    }
    rope.update(ropeArgs(player, anchor.at()));
    AdaptApi.scheduler().runEntity(player, () -> tighten(player, rope), ROPE_REFRESH_TICKS);
  }

  private static FxArgs ropeArgs(PlayerRef player, Loc at) {
    Loc feet = player.location();
    return FxArgs.builder().number("x", at.x() - feet.x()).number("y", at.y() - feet.y())
        .number("z", at.z() - feet.z()).build();
  }

  /** The pull fired: the rope reels in and the axe comes free into the hand as the player arrives. */
  private void pulled(PlayerRef player, MotionResult result) {
    Anchor anchor = anchors.remove(player.uuid());
    if (anchor == null) {
      return;
    }
    int travel = Math.max(2, (int) Math.ceil(Math.sqrt(anchor.at().distanceSquared(player.location()))
        / Math.max(0.1D, getConfig().maxSpeed)));
    AdaptApi.scheduler().runEntity(player, () -> {
      anchor.rope().end();
      AxesKit.recall(player, anchor.axe());
    }, travel);
  }

  /** The modded tether: a stuck axe becomes the pull target of the tether kernel until it is used or times out. */
  private void anchored(PlayerRef player, ThrownHit hit) {
    int level = getActiveLevel(player);
    if (hit.block() == null || hit.entity() != null || level <= 0
        || !player.world().uid().equals(hit.at().world().uid())) {
      return;
    }
    double range = byLevel(getConfig().rangeByLevel, level);
    if (hit.at().distanceSquared(player.location()) > range * range) {
      return;
    }
    Loc at = hit.at();
    UUID axe = hit.thrown().entity().uuid();
    FxAttach rope = Fx.attach(this, player, new FxCue(AxesDeclarations.CUE_HATCHET_ROPE, ropeArgs(player, at)),
        FxKind.AESTHETIC, player);
    Anchor previous = anchors.put(player.uuid(), new Anchor(axe, at, rope));
    if (previous != null) {
      previous.rope().end();
    }
    tighten(player, rope);
    MotionTuning tuning = new MotionTuning(level, Map.of("active", 1D, "tx", at.x(), "ty", at.y(), "tz", at.z(),
        "speed", getConfig().maxSpeed, "cooldown", 10D));
    if (AxeMotion.grant(player, AxesDeclarations.KERNEL_HATCHET_TETHER, tuning)) {
      AdaptApi.scheduler().runEntity(player, () -> {
        AxeMotion.grant(player, AxesDeclarations.KERNEL_HATCHET_TETHER, MotionTuning.ofLevel(level));
        Anchor left = anchors.get(player.uuid());
        if (left != null && left.axe().equals(axe)) {
          anchors.remove(player.uuid());
          left.rope().end();
        }
      }, ANCHOR_TICKS);
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    PlayerRef player = AxesKit.thrower(ball);
    if (player == null || e.hitBlock() == null || e.hitEntity() != null || getActiveLevel(player) <= 0
        || !player.world().uid().equals(ball.world().uid())) {
      return;
    }
    fire(player, null, ball.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    Loc impact = use.at();
    PlayerRef player = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (e == null || impact == null || impact.distanceSquared(player.location()) > range * range || !spendDash(player)) {
      return Outcome.MISSED;
    }
    Vec3 pull = impact.position().subtract(player.location().position());
    double distance = pull.length();
    if (distance < 1D) {
      return Outcome.MISSED;
    }
    AxesKit.recall(player, e.projectile().uuid());
    player.setVelocity(pull.multiply(1D / distance).multiply(Math.min(getConfig().maxSpeed, distance * getConfig().speedPerBlock))
        .add(0D, getConfig().lift, 0D));
    player.setFallDistance(0F);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .line(Particles.CRIT, impact.x(), impact.y(), impact.z(), 10)
        .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.7F, 1.3F);
    return Outcome.INSTANT;
  }

  private static boolean spendDash(PlayerRef player) {
    AgilityAirDash dash = owned(AgilityAirDash.ID, AgilityAirDash.class);
    int level = AxesKit.level(player, dash);
    if (level <= 0 || player.isOnGround()) {
      return true;
    }
    int used = dash.chargesUsed.getOrDefault(player.uuid(), 0);
    int max = dash.getMaxCharges(level);
    if (used >= max) {
      return false;
    }
    dash.chargesUsed.put(player.uuid(), used + 1);
    HudStatus.charges(player.uuid(), dash, Math.max(0, max - used - 1), max);
    return true;
  }

  @ConfigDescription("A thrown axe that sticks in a block pulls you to it and spends one Air Dash charge in the air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest pull in blocks at levels 1, 2 and 3.", impact = "Higher values reach farther anchors.")
    double[] rangeByLevel = {10D, 14D, 18D};
    @ConfigDoc(value = "Pull speed per block of distance, in blocks per tick.", impact = "Raise it if you land short.")
    double speedPerBlock = 0.16D;
    @ConfigDoc(value = "Fastest pull, in blocks per tick.", impact = "Higher values allow faster long pulls.")
    double maxSpeed = 2.4D;
    @ConfigDoc(value = "Upward speed added to the pull.", impact = "Higher values arc the pull higher.")
    double lift = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{14_000L, 11_000L, 8_000L};
    }
  }
}
