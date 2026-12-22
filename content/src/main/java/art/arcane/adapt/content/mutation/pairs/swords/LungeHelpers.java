package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

/** Movement, footing and golem lookups the lunge and cyclone abilities share. */
public final class LungeHelpers {
  private static final double GRAVITY = 0.08D;
  /** Share of horizontal speed a walking body keeps each tick on plain ground: block slipperiness 0.6 times air drag 0.91. */
  private static final double GROUND_KEEP = 0.546D;
  /** Server-decided pushes of the acting player, played at once on their client where movement is predicted. */
  static final KernelGrants LUNGE_PUSH = SwordsLungeStrike.PUSH;
  static final KernelGrants BLINK = new KernelGrants(SwordsDeclarations.KERNEL_BLINK);
  static final KernelGrants RIFT_LUNGE = new KernelGrants(SwordsDeclarations.KERNEL_RIFT_LUNGE);
  static final KernelGrants SKY_HOLD = new KernelGrants(SwordsDeclarations.KERNEL_SKY_DUEL);

  private LungeHelpers() {
  }

  /** A directed strike must land at the checked spot. A redirect elsewhere would give the swing remote reach. */
  static boolean blink(Adaptation<?> owner, KernelGrants via, PlayerRef player, Loc destination) {
    return blink(owner, via, player, destination, null);
  }

  static boolean blink(Adaptation<?> owner, KernelGrants via, PlayerRef player, Loc destination,
                       @Nullable Runnable landed) {
    if (!player.location().sameWorld(destination) || !RiftBlinkPath.isSafeDestination(destination, player.height())) {
      return false;
    }
    Loc admitted = RiftBlink.admitPredicted(owner, player, player.location(), destination);
    if (admitted == null || admitted.distanceSquared(destination) > 1.0E-6D) {
      return false;
    }
    if (via.moveTo(player, admitted, 2)) {
      if (landed != null) {
        landed.run();
      }
      return true;
    }
    CompletableFuture<Boolean> moved = player.teleport(admitted, TeleportCause.PLUGIN);
    if (moved.isDone()) {
      if (moved.isCompletedExceptionally() || !Boolean.TRUE.equals(moved.getNow(false))) {
        return false;
      }
      if (landed != null) {
        landed.run();
      }
    } else if (landed != null) {
      moved.thenAccept((Boolean success) -> {
        if (Boolean.TRUE.equals(success)) {
          AdaptApi.scheduler().runEntity(player, () -> {
            Loc actual = player.location();
            if (player.isOnline() && !player.isDead() && actual.sameWorld(admitted)
                && actual.distanceSquared(admitted) <= 1D) {
              landed.run();
            }
          });
        }
      });
    }
    return true;
  }

  /**
   * The ground velocity that slides the player about {@code blocks} toward {@code target} on plain ground, level with
   * the ground; along the player's facing when the target is straight above or below.
   */
  public static Vec3 dash(PlayerRef player, LivingRef target, double blocks) {
    Vec3 toward = target.location().position().subtract(player.location().position()).withY(0D);
    Vec3 direction = toward.lengthSquared() < 1.0E-6D ? facing(player) : toward.normalize();
    return direction.multiply(Math.max(0D, blocks) * (1D - GROUND_KEEP));
  }

  /** The player's horizontal facing as a unit vector; +z when they look straight up or down. */
  static Vec3 facing(PlayerRef player) {
    Vec3 forward = player.location().direction().withY(0D);
    return forward.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : forward.normalize();
  }

  /** The upward speed that carries an entity about {@code blocks} high. */
  static double liftSpeed(double blocks) {
    return Math.sqrt(2D * GRAVITY * Math.max(0D, blocks)) * 1.05D;
  }

  /** Whether a body fits at {@code at}: feet and head clear and firm ground below. */
  static boolean standable(Loc at) {
    WorldRef world = at.world();
    BlockRef feet = world.blockAt(at);
    return feet.isPassable() && !feet.isLiquid() && feet.relative(0, 1, 0).isPassable()
        && feet.relative(0, -1, 0).isSolid();
  }

  /** Whether {@code target} is holding up a shield. */
  static boolean blocking(LivingRef target) {
    if (target instanceof PlayerRef player) {
      return player.isBlocking();
    }
    return target.isHandRaised() && target.activeItem() != null && BlockingShields.isShield(target.activeItem());
  }

  /** Whether the player stands in water or under falling rain. */
  static boolean wet(PlayerRef player) {
    return wet((LivingRef) player);
  }

  /** Whether {@code living} stands in water or under falling rain. */
  static boolean wet(LivingRef living) {
    Loc at = living.location();
    return living.isInWater() || at.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ());
  }

  /** The player's golems within {@code radius} of {@code center}, nearest first, at most 8. */
  static List<LivingRef> golems(PlayerRef player, Loc center, double radius) {
    List<LivingRef> golems = new ArrayList<>();
    double reach = radius * radius;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef golem && !golem.isDead() && golem.location().distanceSquared(center) <= reach
          && ownsGolem(player, golem)) {
        golems.add(golem);
      }
    }
    golems.sort(Comparator.comparingDouble((LivingRef golem) -> golem.location().distanceSquared(center)));
    return golems.size() > 8 ? List.copyOf(golems.subList(0, 8)) : golems;
  }

  /** Whether {@code golem} is bound to the player, or a golem they built or own. */
  static boolean ownsGolem(PlayerRef player, LivingRef golem) {
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isPresent()) {
      return player.uuid().equals(bound.get().owner()) && !bound.get().isDormant();
    }
    return golem.has(EntityTrait.GOLEM) && (player.uuid().equals(golem.tameOwner())
        || (golem instanceof MobRef mob && mob.isPlayerCreated()));
  }

  /** The creature {@code golem} is fighting, or null. */
  static @Nullable LivingRef fighting(LivingRef golem) {
    return golem instanceof MobRef mob ? mob.target() : null;
  }

  /**
   * Tells which sword hits release Crimson Cyclone's slash through Tempest Flow: a critical hit at full flow with the
   * slash's 6 s cooldown passed since the last release this clock saw.
   */
  static final class SlashClock {
    private static final long COOLDOWN_MILLIS = 6_000L;

    private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();

    /** Whether {@code e} releases the slash; read at HIGH priority or earlier, before Tempest Flow builds the stack. */
    boolean released(EntityDamageByEntityEvent e, PlayerRef player) {
      long now = System.currentTimeMillis();
      if (!SwordsKit.cycloneSwing(player, e.isCritical()) || now < readyAt.getOrDefault(player.uuid(), 0L)) {
        return false;
      }
      readyAt.put(player.uuid(), now + COOLDOWN_MILLIS);
      return true;
    }

    void forget(UUID player) {
      readyAt.remove(player);
    }
  }
}
