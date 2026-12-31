package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Ranged, third ability: a shot Untouchable sidesteps outlines its shooter for the owner, and the
 * owner's next shot within the window locks onto it with no aim needed, hits harder and pierces one more. The lock
 * flies as Trueflight's own when the owner has it, else as a homing bolt; either way Trueflight's target rules apply.
 */
public final class ReturnFire extends PairAbility<ReturnFire.Config> {
  static final Id CUE = Id.adapt("agility/return_fire");
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();
  private final Map<UUID, Mark> marks = playerState();
  private final Map<UUID, Release> releases = playerState();
  private final Map<UUID, Seek> seeking = new ConcurrentHashMap<>();

  public ReturnFire(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    requires(Untouchable.ID);
    setInterval(50);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !seeking.isEmpty();
  }

  /**
   * Turns each seeking arrow once and keeps its tracer. Steering starts here rather than in the shot event, where
   * Paper has not spawned the arrow yet.
   */
  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Seek> it = seeking.values().iterator();
    while (it.hasNext()) {
      Seek seek = it.next();
      if (now > seek.untilTick() || !seek.arrow().isValid() || seek.arrow().isInBlock()) {
        if (seek.tracer() != null) {
          seek.tracer().end();
        }
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(seek.arrow(), () -> step(seek, seek.untilTick() - now));
    }
  }

  @Override
  public void unregister() {
    for (Seek seek : seeking.values()) {
      if (seek.tracer() != null) {
        seek.tracer().end();
      }
    }
    seeking.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().damageBonus, 0), 2);
    statLore(v, Format.f(getConfig().extraPierce), 3);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      dodges.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    ProjectileRef shot = dodges.dodged(e);
    if (shot == null || !(shot.shooter() instanceof LivingRef shooter) || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !TargetRules.harmable(this, player, shooter)) {
      return;
    }
    long window = byLevel(getConfig().windowMillisByLevel, level);
    marks.put(player.uuid(), new Mark(shooter, AdaptApi.clock().millis() + window));
    MarkStyle outline = MarkStyle.outline(SkillMaterial.RANGED_LIGHT);
    MarkPort.current().entity("agility", "return_fire", player, shooter,
        shooter instanceof PlayerRef ? outline : outline.seenThroughWalls(), (int) (window / 50L));
  }

  /** Before Trueflight hears the shot, so the dodge's lock wins over a draw-time lock on someone else. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, arrow)) {
      return;
    }
    int level = getActiveLevel(player);
    long tick = AdaptApi.clock().tick();
    Release release = releases.get(player.uuid());
    if (release != null && release.tick() == tick && release.launcher().equals(e.bow().type())) {
      if (level > 0 && release.target().isValid() && !release.target().isDead()) {
        home(player, arrow, release.target());
      }
      return;
    }
    Mark mark = marks.remove(player.uuid());
    if (mark == null || level <= 0 || AdaptApi.clock().millis() > mark.until() || !mark.shooter().isValid()
        || mark.shooter().isDead() || !TargetRules.harmable(this, player, mark.shooter())) {
      return;
    }
    if (fire(player, mark.shooter(), mark.shooter().location(), false, arrow)) {
      releases.put(player.uuid(), new Release(tick, e.bow().type(), mark.shooter()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    if (arrow == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    arrow.setDamage(arrow.damage() * (1D + getConfig().damageBonus));
    arrow.setPierceLevel(arrow.pierceLevel() + getConfig().extraPierce);
    home(use.player(), arrow, target);
    return Outcome.QUIET;
  }

  /**
   * Sends {@code arrow} after {@code target} as Trueflight's lock when the owner has Trueflight, else as a homing
   * bolt where bolts exist, else by steering it here. A trident is never replaced.
   */
  private void home(PlayerRef player, ProjectileRef arrow, LivingRef target) {
    FxAttach tracer = Fx.attach(this, arrow, AgilityMoves.cue(CUE, this), FxKind.AESTHETIC, player);
    Trueflight trueflight = trueflight();
    if (trueflight != null && trueflight.home(player, arrow, target)) {
      trueflight.locks.remove(player.uuid());
      seeking.put(arrow.uuid(), new Seek(player, arrow, null, tracer, AdaptApi.clock().tick() + getConfig().seekTicks));
      return;
    }
    Optional<Bolt> bolt = RangedProjectiles.TRIDENT.equals(arrow.type()) ? Optional.empty()
        : BoltPort.current().adopt(arrow, BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .trail(Id.adapt("living_arrow_trail")).build());
    if (bolt.isPresent()) {
      bolt.get().home(target, getConfig().turnPerTick * 90.0D);
      if (tracer != null) {
        tracer.end();
      }
      return;
    }
    seeking.put(arrow.uuid(), new Seek(player, arrow, target, tracer, AdaptApi.clock().tick() + getConfig().seekTicks));
  }

  private static @Nullable Trueflight trueflight() {
    Trueflight trueflight = PairAbility.owned(Trueflight.ID, Trueflight.class);
    return trueflight == null || !trueflight.isEnabled() ? null : trueflight;
  }

  /** Bends the arrow a step toward the marked shooter when this ability steers it; plain clients get a tracer puff. */
  private void step(Seek seek, long ticksLeft) {
    ProjectileRef arrow = seek.arrow();
    EntityRef target = seek.target();
    if (target != null && target.isValid() && !target.isDead()) {
      Vec3 velocity = arrow.velocity();
      double speed = Math.max(velocity.length(), getConfig().minSpeed);
      Vec3 toward = target.location().position().add(0D, target.height() / 2D, 0D).subtract(arrow.location().position());
      if (toward.lengthSquared() > 1.0E-4D) {
        Vec3 wanted = toward.normalize().multiply(speed);
        Vec3 steered = velocity.add(wanted.subtract(velocity).multiply(getConfig().turnPerTick));
        arrow.setVelocity(steered.normalize().multiply(speed));
      }
    }
    if ((seek.tracer() == null || !seek.tracer().active()) && ticksLeft % getConfig().plainTracerTicks == 0) {
      Fx.now(this, arrow, FxPriority.TRAIL, FxKind.AESTHETIC, seek.player())
          .particle(Particles.dust(SkillMaterial.RANGED_LIGHT, 0.6F), 1, 0D, 0D, 0D, 0D, 0D);
    }
  }

  /** A shot this ability follows; {@code target} is null when Trueflight steers it and only the tracer is kept. */
  private record Seek(PlayerRef player, ProjectileRef arrow, @Nullable EntityRef target, @Nullable FxAttach tracer,
                      long untilTick) {
  }

  private record Mark(LivingRef shooter, long until) {
  }

  /** The marked shooter a release seeks, so every arrow of one crossbow multishot follows it. */
  private record Release(long tick, Id launcher, LivingRef target) {
  }

  @ConfigDescription("A sidestepped shot outlines its shooter, and your next shot locks onto it, hits harder and pierces further.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the outline and the answer last after a dodge at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to return fire.")
    long[] windowMillisByLevel = {4_000L, 6_000L, 8_000L};
    @ConfigDoc(value = "Damage added to the answering shot, as a share of its own.", impact = "Higher values make the answer hit harder.")
    double damageBonus = 0.5D;
    @ConfigDoc(value = "Extra creatures the answering arrow passes through.", impact = "Higher values pierce further.")
    int extraPierce = 1;
    @ConfigDoc(value = "Ticks a seeking arrow steers and keeps its tracer.", impact = "Higher values follow targets further.")
    int seekTicks = 60;
    @ConfigDoc(value = "How much of the turn toward the target an arrow makes each tick, from 0 to 1, when Trueflight does not steer it.", impact = "Higher values turn sharper.")
    double turnPerTick = 0.35D;
    @ConfigDoc(value = "Least speed a seeking arrow keeps, in blocks per tick.", impact = "Higher values keep it flying.")
    double minSpeed = 1.5D;
    @ConfigDoc(value = "Ticks between tracer puffs players without the Adapt client see.", impact = "Lower values draw a denser tracer.")
    int plainTracerTicks = 2;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ANY);
  }
}
