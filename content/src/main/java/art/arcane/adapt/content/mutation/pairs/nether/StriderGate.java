package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftDoorway;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Rift, third ability: an ender pearl or Rift Gate jump you make from a strider's back takes the
 * strider along, and you land back in the saddle. A pearl throws the rider out of the saddle before it lands, so a
 * strider left a moment before the jump still counts.
 */
public final class StriderGate extends PairAbility<StriderGate.Config> {
  private final Map<UUID, Dismount> dismounts = new ConcurrentHashMap<>();

  public StriderGate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    RiftDoorway.carry(getId(), this::carries);
  }

  private boolean carries(PlayerRef rider, EntityRef vehicle, Loc destination) {
    int level = getActiveLevel(rider);
    LivingRef strider = NetherKit.strider(rider);
    if (level <= 0 || strider == null || !strider.uuid().equals(vehicle.uuid()) || !canCarry(rider, strider)
        || !canInteract(rider, destination) || !checkRegion(rider, destination)) {
      return false;
    }
    double range = byLevel(getConfig().carryRangeByLevel, level);
    return !strider.location().sameWorld(destination) || strider.location().distanceSquared(destination) <= range * range;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().carryRangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    Loc to = e.to();
    if (e.isCancelled() || (e.cause() != TeleportCause.PLUGIN && e.cause() != TeleportCause.ENDER_PEARL) || to == null
        || getActiveLevel(player) <= 0) {
      return;
    }
    boolean jumped = !e.from().sameWorld(to)
        || e.from().distanceSquared(to) >= getConfig().minimumJump * getConfig().minimumJump;
    LivingRef strider = jumped ? mount(player) : null;
    if (strider != null && strider.isValid() && !strider.isDead() && strider.location().sameWorld(e.from())
        && ProtectionProbes.attemptEntityInteract(player, strider)) {
      fire(player, null, to, false, new Jump(strider, to));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDismountEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef rider && e.dismounted() instanceof LivingRef mount
        && NetherKit.STRIDER.equals(mount.type()) && getActiveLevel(rider) > 0) {
      dismounts.put(rider.uuid(), new Dismount(mount, System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    dismounts.remove(e.player().uuid());
  }

  /** The strider the player rides, or the one they left within the ride grace, or null. */
  private @Nullable LivingRef mount(PlayerRef player) {
    LivingRef riding = NetherKit.strider(player);
    if (riding != null) {
      return riding;
    }
    Dismount left = dismounts.remove(player.uuid());
    return left != null && System.currentTimeMillis() - left.at() < getConfig().rideGraceMillis ? left.strider() : null;
  }

  private static boolean arrived(PlayerRef rider, Loc to) {
    return rider.isOnline() && !rider.isDead() && rider.location().sameWorld(to)
        && rider.location().distanceSquared(to) <= 4D;
  }

  private static boolean canCarry(PlayerRef player, LivingRef strider) {
    return strider.isValid() && !strider.isDead()
        && strider.passengers().stream().allMatch((EntityRef rider) -> rider.uuid().equals(player.uuid()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Jump jump = context(Jump.class);
    if (jump == null || !canCarry(use.player(), jump.strider()) || !canInteract(use.player(), jump.to())
        || !checkRegion(use.player(), jump.to())) {
      return Outcome.MISSED;
    }
    double range = byLevel(getConfig().carryRangeByLevel, use.level());
    if (jump.strider().location().sameWorld(jump.to()) && jump.strider().location().distanceSquared(jump.to()) > range * range) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef strider = jump.strider();
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!arrived(player, jump.to()) || !canInteract(player, jump.to()) || !checkRegion(player, jump.to())
          || !RiftBlinkPath.isSafeDestination(jump.to(), strider.height() + player.height())) {
        return;
      }
      AdaptApi.scheduler().runEntity(strider, () -> {
        if (!canCarry(player, strider) || !ProtectionProbes.attemptEntityInteract(player, strider)) {
          return;
        }
        strider.teleport(jump.to(), TeleportCause.PLUGIN).thenAccept((Boolean moved) -> {
          if (Boolean.TRUE.equals(moved)) {
            AdaptApi.scheduler().runEntity(strider, () -> {
              if (arrived(player, strider.location()) && canCarry(player, strider) && player.vehicle() == null) {
                strider.addPassenger(player);
              }
            }, 1);
          }
        });
      });
    }, 1);
    cue(jump.to(), FxCue.of(NetherDeclarations.Cues.GATE_LANDING), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.PORTAL, 16, 0.8D));
    return Outcome.INSTANT;
  }

  private record Jump(LivingRef strider, Loc to) {
  }

  private record Dismount(LivingRef strider, long at) {
  }

  @ConfigDescription("Take your strider through a Rift Gate or along on a pearl jump. It follows a successful landing with room for both of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest jump the strider is carried on, in blocks, at levels 1, 2 and 3.", impact = "Higher values bring the strider on longer gates.")
    double[] carryRangeByLevel = {64D, 128D, 256D};
    @ConfigDoc(value = "Shortest teleport that counts as a gate jump, in blocks.", impact = "Higher values ignore small nudges.")
    double minimumJump = 4D;
    @ConfigDoc(value = "How long after leaving a strider's saddle a jump still takes it along, in milliseconds.", impact = "Higher values forgive a later throw.")
    long rideGraceMillis = 1500L;
  }
}
