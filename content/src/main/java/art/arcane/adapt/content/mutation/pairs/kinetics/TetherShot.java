package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kinetics leading Ranged, second ability: an arrow that hits a creature marks it, and using a mace within the mark's
 * time pulls you along a rising arc onto it, landing as a smash. The arc never deals you fall damage.
 */
public final class TetherShot extends PairAbility<TetherShot.Config> {
  static final Id CUE = Id.adapt("kinetics/tether_shot");
  static final int PHASE_MARK = 0;
  static final int PHASE_PULL = 1;
  static final int PHASE_LAND = 2;
  private static final Id SMASH_HEAVY = Id.minecraft("item.mace.smash_ground_heavy");
  private static final Id CROSSBOW_LOAD = Id.minecraft("item.crossbow.loading_end");
  private final Map<UUID, Mark> marks = playerState();
  private final Map<UUID, Pull> pulls = playerState();
  private final Map<UUID, UUID> armed = playerState();

  public TetherShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().minFallByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef arrow = e.projectile();
    if (!(arrow.shooter() instanceof PlayerRef p) || !(e.hitEntity() instanceof LivingRef target)
        || target.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0 || !TargetRules.harmable(this, p, target)) {
      return;
    }
    marks.put(p.uuid(), new Mark(target, AdaptApi.clock().tick() + getConfig().markTicks));
    Vec3 to = target.location().add(0D, target.height() * 0.5D, 0D).position().subtract(p.location().position());
    cue(p.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", PHASE_MARK).vector("to", to)
            .integer("ticks", getConfig().markTicks).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, p,
        (FxEmitter fx) -> fx.line(Particles.CRIT, to.x(), to.y() + 1D, to.z(), 8));
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (!e.action().isRightClick() || e.hand() == Hand.OFF_HAND || !ItemKinds.isMace(p.inventory().mainHand())
        || pulls.containsKey(p.uuid()) || getActiveLevel(p) <= 0) {
      return;
    }
    LivingRef target = marked(p);
    if (target != null) {
      fire(p, target, target.location(), false);
    }
  }

  /** The creature the player's live mark is on, else null; a dead or expired mark is dropped. */
  @Nullable LivingRef marked(PlayerRef p) {
    Mark mark = marks.get(p.uuid());
    if (mark == null) {
      return null;
    }
    if (mark.until() < AdaptApi.clock().tick() || !mark.target().isValid() || mark.target().isDead()) {
      marks.remove(p.uuid(), mark);
      return null;
    }
    return mark.target();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Config c = getConfig();
    if (target == null || !target.location().sameWorld(p.location())
        || target.location().distance(p.location()) > byLevel(c.rangeByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Loc landing = RiftBlink.admitPredicted(this, p, p.location(), target.location());
    if (landing == null) {
      return Outcome.MISSED;
    }
    double range = byLevel(c.rangeByLevel, use.level());
    AtomicReference<Loc> last = new AtomicReference<>(target.location());
    boolean launched = KineticsKit.arcTo(this, p, () -> {
      if (target.isValid() && !target.isDead() && target.location().sameWorld(p.location())
          && target.location().distance(p.location()) <= range) {
        last.set(target.location());
      }
      return last.get();
    }, byLevel(c.minFallByLevel, use.level()), c.steer, (Loc next) -> admits(p, next));
    if (!launched) {
      return Outcome.MISSED;
    }
    marks.remove(p.uuid());
    FallGuard.arm(p, this, c.guardMillis, true);
    pulls.put(p.uuid(), new Pull(target.uuid(), use.level(), AdaptApi.clock().tick()));
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    Vec3 to = target.location().add(0D, target.height() * 0.5D, 0D).position().subtract(p.location().position());
    cue(p.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", PHASE_PULL).vector("to", to).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .line(Particles.CRIT, to.x(), to.y() + 1D, to.z(), 10)
            .sound(CROSSBOW_LOAD, 0.9F, 1.1F));
    return Outcome.QUIET;
  }

  /** Each step of the pull must stay where the player may go; a refused step ends the pull there. */
  private boolean admits(PlayerRef p, Loc next) {
    if (canInteract(p, next) && checkRegion(p, next)) {
      return true;
    }
    Vec3 velocity = p.velocity();
    p.setVelocity(new Vec3(0D, Math.min(0D, velocity.y()), 0D));
    return false;
  }

  /** Paper and the mod loaders: raise the fall before vanilla scores the landing blow. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    if (e.willAttack() && e.attacked() instanceof LivingRef target) {
      request(e.player(), target);
    }
  }

  /** Spigot posts no pre-attack event: MaceSmash adds the missing smash to this hit at HIGH instead. */
  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p
        && e.entity() instanceof LivingRef target && !target.uuid().equals(armed.get(p.uuid()))) {
      request(p, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void landed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || !target.uuid().equals(armed.get(p.uuid()))) {
      return;
    }
    armed.remove(p.uuid());
    pulls.remove(p.uuid());
    if (e.isCancelled()) {
      return;
    }
    addStat(p, "kinetics.tether-shot.smashes", 1);
    cue(target.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", PHASE_LAND)
            .id("block", KineticsKit.ground(target).type()).number("radius", Math.max(1D, target.width() * 2D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(KineticsKit.ground(target).state()), 14, 0D, 0.1D, 0D, 0.6D, 0.1D)
            .sound(SMASH_HEAVY, 1F, 0.9F));
  }

  /** The pull ends at the first landing, so the forced smash never carries to a later blow. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    Pull pull = pulls.get(p.uuid());
    if (pull != null && AdaptApi.clock().tick() - pull.tick() > 1L && (p.isOnGround() || p.isInWater() || p.isFlying())) {
      pulls.remove(p.uuid(), pull);
      armed.remove(p.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    pulls.remove(e.player().uuid());
    armed.remove(e.player().uuid());
  }

  private void request(PlayerRef p, LivingRef target) {
    Pull pull = pulls.get(p.uuid());
    if (pull == null || !pull.target().equals(target.uuid()) || !ItemKinds.isMace(p.inventory().mainHand())
        || !TargetRules.harmable(this, p, target)) {
      return;
    }
    if (MaceSmash.forceHeight(p, byLevel(getConfig().minFallByLevel, pull.level()))) {
      armed.put(p.uuid(), target.uuid());
    }
  }

  /** An arrow mark: the creature and the tick the mark runs out. */
  private record Mark(LivingRef target, long until) {
  }

  /** A pull in flight: the creature it aims at, the level it was made at and the tick it left. */
  private record Pull(UUID target, int level, long tick) {
  }

  @ConfigDescription("After an arrow hits a creature, use your mace to be pulled onto it and land as a smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far away the marked creature may be at levels 1, 2 and 3, in blocks.", impact = "Higher values pull from farther away.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Least fall the landing counts as at levels 1, 2 and 3, in blocks.", impact = "Higher values make the landing hit harder.")
    double[] minFallByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "How long an arrow's mark lasts, in ticks.", impact = "Higher values leave longer to switch to the mace.")
    int markTicks = 60;
    @ConfigDoc(value = "How far the arc is re-aimed after a creature that moves, in blocks.", impact = "Higher values make the pull harder to dodge.")
    double steer = 6D;
    @ConfigDoc(value = "Longest time the pull's fall guard waits for a landing, in milliseconds.", impact = "Higher values cover longer flights.")
    long guardMillis = 10_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
