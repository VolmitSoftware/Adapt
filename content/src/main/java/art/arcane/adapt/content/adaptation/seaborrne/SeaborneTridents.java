package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Trident Mastery's trident handling for one owning adaptation: thrown tridents carry the owner's level, hits with
 * them are recognised, and a recalled trident homes back to its thrower.
 */
public final class SeaborneTridents {
  public static final Id TRIDENT = Id.minecraft("trident");
  private static final int MAX_RECALL_TICKS = 120;
  private static final double PICKUP_DISTANCE = 1.6;
  private static final DataKey<Byte> RELEASED_KEY = DataKey.adapt("seaborne_trident_released", DataCodecs.BYTE);
  private static final DataKey<Byte> TURNED_KEY = DataKey.adapt("seaborne_trident_turned", DataCodecs.BYTE);
  private static final DataKey<Byte> RETURNED_KEY = DataKey.adapt("seaborne_trident_returned", DataCodecs.BYTE);
  private static final double OWNER_RETURN_SPEED = 1.6D;
  /** Each owner's last thrown trident that stuck in a block, by owner. */
  private static final Map<UUID, Stuck> STUCK = new ConcurrentHashMap<>();

  private final Adaptation<?> owner;
  private final DataKey<Integer> levelKey;
  private final Recall recall;

  public SeaborneTridents(Adaptation<?> owner, DataKey<Integer> levelKey, Recall recall) {
    this.owner = owner;
    this.levelKey = levelKey;
    this.recall = recall;
  }

  /**
   * The thrower or wielder and the level this owner hit with, or null when the damage is not its trident hit. Ability
   * damage and fixed strikes are never trident hits, even with a trident in hand.
   */
  public Hit resolveHit(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing() || AbilityDamage.fixed(e)) {
      return null;
    }
    EntityRef damager = e.damager();
    if (damager instanceof ProjectileRef trident && TRIDENT.equals(trident.type())
        && trident.shooter() instanceof PlayerRef shooter) {
      Integer level = trident.data().get(levelKey);
      return level == null || level <= 0 ? null : new Hit(shooter, level, trident);
    }

    if (e.cause() == DamageCause.ENTITY_ATTACK && damager instanceof PlayerRef melee
        && melee.inventory().mainHand().type().equals(TRIDENT)) {
      int level = owner.getActiveLevel(melee);
      return level <= 0 ? null : new Hit(melee, level, null);
    }

    return null;
  }

  public static void strike(EntityDamageByEntityEvent e, double bonus) {
    e.setDamage(e.damage() * (1D + bonus));
  }
  /** Tags a thrown trident with the owner's level and starts its recall after {@code delayTicks} when enabled. */
  public void launch(ProjectileRef trident, PlayerRef thrower, int level, int delayTicks) {
    trident.data().set(levelKey, level);
    if (recall.enabled(thrower)) {
      AdaptApi.scheduler().runEntity(trident, () -> recallTick(trident, thrower, level, 0), delayTicks);
    }
  }

  /** Skips the remaining flight time of a recalled trident so it turns back on its next recall tick. */
  public static void release(ProjectileRef trident) {
    trident.data().set(RELEASED_KEY, (byte) 1);
  }

  /**
   * Turns {@code trident} back to {@code thrower} at once through this owner's recall: a trident this owner already
   * tracks is released, any other trident the thrower owns starts its recall now. False when it is not the thrower's.
   */
  public boolean recallNow(ProjectileRef trident, PlayerRef thrower, int level) {
    if (level <= 0 || !trident.isValid() || trident.isDead() || !TRIDENT.equals(trident.type())
        || !thrower.uuid().equals(trident.shooterId()) || trident.data().has(RETURNED_KEY)) {
      return false;
    }
    boolean tracked = trident.data().has(levelKey);
    release(trident);
    if (!tracked) {
      trident.data().set(levelKey, level);
      AdaptApi.scheduler().runEntity(trident, () -> recallTick(trident, thrower, level, 0), 1);
    }
    return true;
  }

  /** Marks the trident as turned back; true the first time only, so a return is told once. */
  public static boolean markTurned(ProjectileRef trident) {
    if (trident.data().has(TURNED_KEY)) {
      return false;
    }
    trident.data().set(TURNED_KEY, (byte) 1);
    return true;
  }

  /**
   * Returns a thrown trident to its owner's inventory, flying home where Adapt draws thrown items; exactly once per
   * trident. False when it is not the owner's thrown trident or was already returned.
   */
  public static boolean returnToOwner(ProjectileRef trident, PlayerRef owner) {
    if (!trident.isValid() || trident.isDead() || !TRIDENT.equals(trident.type())
        || !owner.uuid().equals(trident.shooterId()) || trident.data().has(RETURNED_KEY)) {
      return false;
    }
    ItemRef item = trident.item();
    if (item == null || item.isEmpty()) {
      return false;
    }
    trident.data().set(RETURNED_KEY, (byte) 1);
    Loc from = trident.location();
    STUCK.remove(owner.uuid());
    if (ThrownPort.current().available() && from.sameWorld(owner.location())) {
      Vec3 toOwner = owner.location().add(0D, 1.0D, 0D).position().subtract(from.position());
      ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
          .spin(0D)
          .gravity(0D)
          .drag(0D)
          .returns(ThrownSpec.Return.AFTER_TICKS, 0)
          .lifetimeTicks(MAX_RECALL_TICKS)
          .onReturn((Thrown thrown) -> AdaptApi.scheduler().runEntity(owner, () -> catchReturned(owner, item)))
          .keeps(item)
          .build();
      Vec3 heading = toOwner.lengthSquared() <= 0.000001D ? Vec3.ZERO : toOwner.normalize().multiply(OWNER_RETURN_SPEED);
      if (ThrownPort.current().throwItem(owner, item.copy(), from, heading, spec).isPresent()) {
        trident.remove();
        return true;
      }
    }
    trident.remove();
    AdaptApi.scheduler().runEntity(owner, () -> catchReturned(owner, item));
    return true;
  }

  /** Records a player's thrown trident sticking in a block, for {@link #stuck}. */
  public static void recordHit(ProjectileHitEvent e) {
    ProjectileRef trident = e.projectile();
    if (e.hitBlock() != null && TRIDENT.equals(trident.type()) && trident.shooter() instanceof PlayerRef owner) {
      STUCK.put(owner.uuid(), new Stuck(trident, e.hitBlock()));
    }
  }

  /** The owner's thrown trident still stuck in a block, with that block; null when none is. */
  public static @Nullable Stuck stuck(PlayerRef owner) {
    Stuck stuck = STUCK.get(owner.uuid());
    if (stuck == null) {
      return null;
    }
    ProjectileRef trident = stuck.trident();
    if (trident.isValid() && !trident.isDead() && trident.isInBlock()) {
      return stuck;
    }
    STUCK.remove(owner.uuid(), stuck);
    return null;
  }

  public static void forget(UUID owner) {
    STUCK.remove(owner);
  }

  /** Trident Mastery's damage bonus fraction at the player's working level; 0 without it. */
  public static double masteryBonus(@Nullable SeaborneTridentMastery mastery, PlayerRef player) {
    int level = Mutations.workingLevel(mastery, player);
    return level <= 0 ? 0D : damageBonus(mastery.getConfig().damageBonusBase, mastery.getConfig().damageBonusFactor,
        mastery.getLevelPercent(level));
  }

  /** Trident Mastery's recall speed at the player's working level; 0 without it. */
  public static double masteryRecallSpeed(@Nullable SeaborneTridentMastery mastery, PlayerRef player) {
    int level = Mutations.workingLevel(mastery, player);
    return level <= 0 ? 0D : recallSpeed(mastery.getConfig().recallSpeedBase, mastery.getConfig().recallSpeedFactor,
        mastery.getLevelPercent(level));
  }

  private void recallTick(ProjectileRef trident, PlayerRef p, int level, int ticksLived) {
    if (!trident.isValid() || trident.isDead() || ticksLived > MAX_RECALL_TICKS) {
      return;
    }
    UUID tridentId = trident.uuid();
    if (!AdaptApi.scheduler().runEntity(p, () -> captureRecallTargetOwned(trident, tridentId, p, level, ticksLived))) {
      AdaptApi.log().warn(owner.getId().toString() + " could not schedule recall owner snapshot for " + tridentId + ".");
    }
  }

  private void captureRecallTargetOwned(ProjectileRef trident, UUID tridentId, PlayerRef p, int level, int ticksLived) {
    if (!p.isOnline() || owner.getActiveLevel(p) <= 0 || !recall.enabled(p)) {
      return;
    }
    Loc playerLocation = p.location().add(0D, 1.0D, 0D);
    if (!AdaptApi.scheduler().runEntity(trident,
        () -> applyRecallTargetOwned(trident, tridentId, p, level, ticksLived, playerLocation))) {
      AdaptApi.log().warn(owner.getId().toString() + " could not schedule recall continuation for " + tridentId + ".");
    }
  }

  private void applyRecallTargetOwned(ProjectileRef trident, UUID tridentId, PlayerRef p, int level, int ticksLived,
                                      Loc playerLocation) {
    if (!trident.isValid() || trident.isDead() || ticksLived > MAX_RECALL_TICKS) {
      return;
    }
    if (TemporalFreezeRegistry.isFrozen(trident)) {
      AdaptApi.scheduler().runEntity(trident, () -> recallTick(trident, p, level, ticksLived), 1);
      return;
    }

    Loc tridentLocation = trident.location();
    if (!tridentLocation.sameWorld(playerLocation)) {
      return;
    }

    boolean stuck = trident.isInBlock() || trident.isOnGround();
    if (!stuck && !trident.data().has(RELEASED_KEY) && ticksLived < recall.graceTicks(level)) {
      scheduleNextRecall(trident, p, level, ticksLived);
      return;
    }

    if (markTurned(trident)) {
      recall.turned(p, trident);
    }
    Vec3 toPlayer = playerLocation.position().subtract(tridentLocation.position());
    double distance = toPlayer.length();
    if (distance <= PICKUP_DISTANCE) {
      return;
    }
    if (ThrownPort.current().available() && returnReal(trident, p, level, tridentLocation, toPlayer)) {
      return;
    }

    if (stuck) {
      Loc freed = tridentLocation
          .add(toPlayer.normalize().multiply(0.4D))
          .add(0D, 0.2D, 0D);
      beginReleaseTeleport(trident, tridentId, p, level, ticksLived, freed);
      return;
    }

    trident.setVelocity(toPlayer.normalize().multiply(recall.speed(level)));
    if ((ticksLived & 3) == 0) {
      recall.returning(p, tridentLocation);
    }
    scheduleNextRecall(trident, p, level, ticksLived);
  }

  /**
   * Turns the trident back as Adapt's own thrown item: it leaves the block or its flight, flies home on a curve
   * computed in its own tick and lands in the thrower's inventory. False when no thrown item could be made.
   */
  private boolean returnReal(ProjectileRef trident, PlayerRef p, int level, Loc from, Vec3 toPlayer) {
    ItemRef item = trident.item();
    if (item == null || item.isEmpty()) {
      return false;
    }
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
        .spin(0D)
        .gravity(0D)
        .drag(0D)
        .returns(ThrownSpec.Return.AFTER_TICKS, 0)
        .lifetimeTicks(MAX_RECALL_TICKS)
        .onReturn((Thrown thrown) -> AdaptApi.scheduler().runEntity(p, () -> catchReturned(p, item)))
        .keeps(item)
        .build();
    Optional<Thrown> thrown = ThrownPort.current().throwItem(p, item.copy(), from,
        toPlayer.normalize().multiply(recall.speed(level)), spec);
    if (thrown.isEmpty()) {
      return false;
    }
    trident.remove();
    Fx.attach(owner, thrown.get().entity(), FxCue.of(SeaborneDeclarations.Cues.RECALL), FxKind.AESTHETIC, p);
    recall.returning(p, from);
    return true;
  }

  private static void catchReturned(PlayerRef p, ItemRef item) {
    for (ItemRef left : p.inventory().addItem(item)) {
      if (left != null && !left.isEmpty()) {
        p.world().dropItemNaturally(p.location().position(), left);
      }
    }
  }

  private void beginReleaseTeleport(ProjectileRef trident, UUID tridentId, PlayerRef p, int level, int ticksLived,
                                    Loc freed) {
    CompletableFuture<Boolean> teleport;
    try {
      teleport = trident.teleport(freed, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error(owner.getId().toString() + " could not start release teleport for " + tridentId + ".", null);
      AdaptApi.log().error("SeaborneTridents failed", error);
      return;
    }
    if (teleport == null) {
      return;
    }
    teleport.whenComplete((Boolean success, Throwable failure) ->
        completeReleaseTeleport(trident, tridentId, p, level, ticksLived, success, failure));
  }

  private void completeReleaseTeleport(ProjectileRef trident, UUID tridentId, PlayerRef p, int level, int ticksLived,
                                       Boolean success, Throwable failure) {
    if (failure != null) {
      AdaptApi.log().error(owner.getId().toString() + " release teleport failed for " + tridentId + ".", null);
      AdaptApi.log().error("SeaborneTridents failed", failure);
    }
    if (!successfulReleaseTeleport(success, failure)) {
      return;
    }
    if (!AdaptApi.scheduler().runEntity(trident, () -> recallTick(trident, p, level, ticksLived))) {
      AdaptApi.log().warn(owner.getId().toString() + " completed release teleport but could not schedule completion for "
          + tridentId + ".");
    }
  }

  private void scheduleNextRecall(ProjectileRef trident, PlayerRef p, int level, int ticksLived) {
    AdaptApi.scheduler().runEntity(trident, () -> recallTick(trident, p, level, ticksLived + 1), 1);
  }

  public static boolean successfulReleaseTeleport(Boolean success, Throwable failure) {
    return failure == null && Boolean.TRUE.equals(success);
  }

  public static double damageBonus(double base, double factor, double levelPercent) {
    return Math.max(0D, base + (levelPercent * factor));
  }

  public static double recallSpeed(double base, double factor, double levelPercent) {
    return base + (levelPercent * factor);
  }

  public interface Recall {
    boolean enabled(PlayerRef thrower);

    double speed(int level);

    int graceTicks(int level);

    void returning(PlayerRef thrower, Loc tridentLocation);

    /** Once per trident, when its recall first turns it back without a hit having turned it already. */
    default void turned(PlayerRef thrower, ProjectileRef trident) {
    }
  }

  /** A thrown trident stuck in {@code block}. */
  public record Stuck(ProjectileRef trident, BlockRef block) {
  }

  /** {@code trident} is null for a melee hit. */
  public record Hit(PlayerRef attacker, int level, ProjectileRef trident) {
  }
}
