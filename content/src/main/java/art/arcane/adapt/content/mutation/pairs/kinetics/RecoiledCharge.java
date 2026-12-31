package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Chronos, third ability: after a running spear hit, a double tap of sneak takes you back to where the
 * run began, facing the target and keeping your speed, and the next spear hit counts as a full Charge Lance charge.
 */
public final class RecoiledCharge extends PairAbility<RecoiledCharge.Config> {
  static final Id CUE_ECHO = Id.adapt("kinetics/charge_echo");
  static final Id CUE_REWIND = Id.adapt("kinetics/charge_rewind");
  private static final Id CHORUS = Id.minecraft("item.chorus_fruit.teleport");
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Deque<Sample>> trails = playerState();
  private final Map<UUID, Mark> marks = playerState();
  private final Map<UUID, Long> lastSneak = playerState();

  public RecoiledCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(KineticsChargeLance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
    statLore(v, Format.f(getConfig().maxDistance, 0), 3);
  }

  /** Samples the run: a point every sample interval while the player moves at charging speed, a short trail kept. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) <= 0) {
      return;
    }
    KineticsKit.track(runs, e);
    Config c = getConfig();
    if (KineticsKit.speed(runs, p) < c.minSpeed) {
      Deque<Sample> standing = trails.computeIfAbsent(p.uuid(), (UUID id) -> new ArrayDeque<>());
      standing.clear();
      standing.addLast(new Sample(System.currentTimeMillis(), e.to()));
      return;
    }
    Deque<Sample> trail = trails.computeIfAbsent(p.uuid(), (UUID id) -> new ArrayDeque<>());
    long now = System.currentTimeMillis();
    if (trail.isEmpty() || now - trail.getLast().millis() >= c.sampleMillis) {
      trail.addLast(new Sample(now, e.to()));
    }
    while (!trail.isEmpty() && now - trail.getFirst().millis() > c.historyMillis) {
      trail.removeFirst();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
    removeMark(e.player());
  }

  /** A running spear hit marks the charge for the window. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) <= 0
        || KineticsKit.speed(runs, combat.attacker()) < getConfig().minSpeed) {
      return;
    }
    PlayerRef p = combat.attacker();
    Deque<Sample> trail = trails.get(p.uuid());
    if (trail == null || trail.isEmpty()) {
      return;
    }
    long window = byLevel(getConfig().windowTicksByLevel, getActiveLevel(p)) * 50L;
    Loc start = trail.getFirst().at();
    marks.put(p.uuid(), new Mark(combat.target(), System.currentTimeMillis() + window));
    if (AnchorPort.current().available()) {
      AnchorPort.current().place(start, new AnchorSpec(getId(), p.uuid().toString(), KineticsKit.cue(CUE_ECHO, this),
          (int) (window / 50L), false));
    }
  }

  /** The second sneak press inside the double tap window, while a marked charge is live, takes the player back. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (!e.isSneaking() || marks.isEmpty() || !marks.containsKey(p.uuid()) || getActiveLevel(p) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = lastSneak.put(p.uuid(), now);
    Mark mark = marks.get(p.uuid());
    if (last != null && now - last <= getConfig().doubleTapMillis && mark.until() >= now) {
      lastSneak.remove(p.uuid());
      fire(p, null, p.location(), false, mark);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Mark mark = context(Mark.class);
    Config c = getConfig();
    Loc from = p.location();
    Loc start = mark == null ? null : earliest(p, from);
    if (start == null) {
      return Outcome.MISSED;
    }
    Loc facing = start.withRotation(yawToward(start, mark.target(), from), pitchToward(start, mark.target(), from));
    Loc arrival = RiftBlink.admitPredicted(this, p, from, facing);
    if (arrival == null || !RiftBlinkPath.isSafeDestination(arrival, p.height())) {
      return Outcome.MISSED;
    }
    Vec3 speed = p.movement();
    Vec3 offset = arrival.position().subtract(from.position());
    marks.remove(p.uuid());
    removeMark(p);
    cue(from, new FxCue(CUE_REWIND, KineticsKit.args(this).number("dx", offset.x()).number("dy", offset.y())
            .number("dz", offset.z()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.line(Particles.END_ROD, offset.x(), offset.y() + 1D, offset.z(),
            Math.max(2, (int) Math.ceil(offset.length() * 2D))).sound(CHORUS, 0.6F, 0.6F));
    if (MotionPush.blink(p, offset)) {
      p.setVelocity(speed);
    } else {
      // A teleport clears the player's speed on arrival.
      p.teleport(arrival, TeleportCause.PLUGIN)
          .thenAccept((Boolean moved) -> AdaptApi.scheduler().runEntity(p, () -> p.setVelocity(speed)));
    }
    KineticsChargeLance.overrideSpeed(p, null, c.grantedSpeed, System.currentTimeMillis() + c.followUpMillis);
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    addStat(p, "kinetics.recoiled-charge.rewinds", 1);
    return Outcome.QUIET;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /**
   * Where the run began: the first point of the current run's trail, or the first one within the farthest rewind of
   * the player when the run was longer than that.
   */
  private @Nullable Loc earliest(PlayerRef p, Loc from) {
    Deque<Sample> trail = trails.get(p.uuid());
    if (trail == null) {
      return null;
    }
    double reach = getConfig().maxDistance * getConfig().maxDistance;
    for (Sample sample : trail) {
      if (sample.at().sameWorld(from) && sample.at().distanceSquared(from) <= reach) {
        return sample.at();
      }
    }
    return null;
  }

  private void removeMark(PlayerRef p) {
    if (AnchorPort.current().available()) {
      AnchorPort.current().find(getId(), p.uuid().toString()).ifPresent((Anchor anchor) -> anchor.remove());
    }
  }

  private static float yawToward(Loc start, LivingRef target, Loc fallback) {
    Vec3 aim = aim(start, target, fallback);
    return (float) Math.toDegrees(Math.atan2(-aim.x(), aim.z()));
  }

  private static float pitchToward(Loc start, LivingRef target, Loc fallback) {
    Vec3 aim = aim(start, target, fallback);
    return (float) -Math.toDegrees(Math.atan2(aim.y(), Math.hypot(aim.x(), aim.z())));
  }

  private static Vec3 aim(Loc start, LivingRef target, Loc fallback) {
    Loc at = target.isValid() && target.location().sameWorld(start) ? target.location() : fallback;
    return at.position().subtract(start.position());
  }

  private record Sample(long millis, Loc at) {
  }

  private record Mark(LivingRef target, long until) {
  }

  @ConfigDescription("After a running spear hit, a double tap of sneak takes you back to where the run began, keeping your speed, and your next spear hit counts as a full charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after the hit the double tap still works at levels 1, 2 and 3, in ticks.", impact = "Higher values leave longer to rewind.")
    int[] windowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Farthest the rewind carries you, in blocks.", impact = "Higher values let a longer run be taken back.")
    double maxDistance = 16D;
    @ConfigDoc(value = "How much of the run is remembered, in milliseconds.", impact = "Higher values let a longer run be taken back to its start.")
    long historyMillis = 4_000L;
    @ConfigDoc(value = "Time between remembered points of the run, in milliseconds.", impact = "Lower values follow the run more closely at more cost.")
    long sampleMillis = 100L;
    @ConfigDoc(value = "Most time between the two sneak presses, in milliseconds.", impact = "Higher values make the double tap easier and likelier to fire by accident.")
    long doubleTapMillis = 350L;
    @ConfigDoc(value = "Run speed that counts as a charge, in blocks per tick; as Charge Lance counts it.", impact = "Higher values need a faster run.")
    double minSpeed = 0.18D;
    @ConfigDoc(value = "How long after the rewind the next spear hit counts as a full charge, in milliseconds.", impact = "Higher values leave longer to land the second charge.")
    long followUpMillis = 3_000L;
    @ConfigDoc(value = "Speed the next spear hit is scored at, in blocks per tick; high enough to reach Charge Lance's cap.", impact = "Lower values give a smaller second charge.")
    double grantedSpeed = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
