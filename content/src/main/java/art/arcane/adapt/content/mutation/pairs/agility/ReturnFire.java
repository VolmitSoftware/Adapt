package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.value.Rgb;
import java.util.Optional;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Ranged, third ability: a shot you sidestep marks its shooter, and your next arrow at it within a few
 * seconds seeks it as Heartseeker would, with no lock needed.
 */
public final class ReturnFire extends PairAbility<ReturnFire.Config> {
  private static final Id CUE_SEEK = Id.adapt("agility/return_fire");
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
  public boolean hasTickDemand() {
    return !seeking.isEmpty();
  }

  /**
   * Turns each seeking arrow once. Steering starts here rather than in the shot event, where Paper has not spawned
   * the arrow yet.
   */
  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Seek> it = seeking.values().iterator();
    while (it.hasNext()) {
      Seek seek = it.next();
      if (now > seek.untilTick() || !seek.arrow().isValid() || seek.arrow().isInBlock() || !seek.target().isValid()
          || seek.target().isDead()) {
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(seek.arrow(), () -> steer(seek, seek.untilTick() - now));
    }
  }

  @Override
  public void unregister() {
    seeking.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().markTicksByLevel, level) * 50L, 0), 1);
  }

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
    if (shot != null && shot.shooter() instanceof LivingRef shooter && e.entity() instanceof PlayerRef player) {
      marks.put(player.uuid(), new Mark(shooter, AgilityMoves.now()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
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
    Mark mark = marks.get(player.uuid());
    if (mark != null && level > 0 && AgilityMoves.now() - mark.at() <= byLevel(getConfig().markTicksByLevel, level)
        && mark.shooter().isValid()) {
      marks.remove(player.uuid());
      if (fire(player, mark.shooter(), mark.shooter().location(), false, arrow)) {
        releases.put(player.uuid(), new Release(tick, e.bow().type(), mark.shooter()));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    if (arrow == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    MarkPort.current().entity("agility", "return_fire", use.player(), target, MarkStyle.outline(new Rgb(126, 196, 228))
        .seenThroughWalls(), getConfig().seekTicks);
    home(use.player(), arrow, target);
    return Outcome.INSTANT;
  }

  /** Sends {@code arrow} after {@code target}, as a homing bolt where bolts exist; a trident is never replaced. */
  private void home(PlayerRef player, ProjectileRef arrow, LivingRef target) {
    Optional<Bolt> bolt = RangedProjectiles.TRIDENT.equals(arrow.type()) ? Optional.empty()
        : BoltPort.current().adopt(arrow, BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .trail(Id.adapt("living_arrow_trail")).build());
    if (bolt.isPresent()) {
      bolt.get().home(target, getConfig().turnPerTick * 90.0D);
      return;
    }
    seeking.put(arrow.uuid(), new Seek(player, arrow, target, AdaptApi.clock().tick() + getConfig().seekTicks));
  }

  /** Bends the arrow a step toward the marked shooter. */
  private void steer(Seek seek, long ticksLeft) {
    ProjectileRef arrow = seek.arrow();
    EntityRef target = seek.target();
    Vec3 velocity = arrow.velocity();
    double speed = Math.max(velocity.length(), getConfig().minSpeed);
    Vec3 toward = target.location().position().add(0D, target.height() / 2D, 0D).subtract(arrow.location().position());
    if (toward.lengthSquared() > 1.0E-4D) {
      Vec3 wanted = toward.normalize().multiply(speed);
      Vec3 steered = velocity.add(wanted.subtract(velocity).multiply(getConfig().turnPerTick));
      arrow.setVelocity(steered.normalize().multiply(speed));
    }
    if (ticksLeft % 3 == 0) {
      cue(arrow.location(), AgilityMoves.cue(CUE_SEEK, this), FxPriority.TRAIL, FxKind.AESTHETIC, seek.player(), (FxEmitter fx) -> fx.burst(Particles.END_ROD, 1, 0D));
    }
  }

  private record Seek(PlayerRef player, ProjectileRef arrow, EntityRef target, long untilTick) {
  }

  private record Mark(LivingRef shooter, long at) {
  }

  /** The marked shooter a release seeks, so every arrow of one crossbow multishot follows it. */
  private record Release(long tick, Id launcher, LivingRef target) {
  }

  @ConfigDescription("A sidestepped shot marks its shooter, and your next arrow seeks it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the mark lasts at levels 1, 2 and 3.", impact = "Higher values give more time to return fire.")
    long[] markTicksByLevel = {80L, 120L, 160L};
    @ConfigDoc(value = "Ticks a seeking arrow steers.", impact = "Higher values follow targets further.")
    int seekTicks = 60;
    @ConfigDoc(value = "How much of the turn toward the target an arrow makes each tick, from 0 to 1.", impact = "Higher values turn sharper.")
    double turnPerTick = 0.35D;
    @ConfigDoc(value = "Least speed a seeking arrow keeps, in blocks per tick.", impact = "Higher values keep it flying.")
    double minSpeed = 1.5D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ANY);
  }
}
