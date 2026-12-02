package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftDoorway;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Nether leading Rift, third ability: a Rift Gate jump you make while riding a strider takes the strider along, and you
 * land back in the saddle.
 */
public final class StriderGate extends PairAbility<StriderGate.Config> {
  public StriderGate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    RiftDoorway.carry(getId(), this::carries);
  }

  private boolean carries(PlayerRef rider, EntityRef vehicle, Loc destination) {
    int level = getActiveLevel(rider);
    LivingRef strider = NetherKit.strider(rider);
    if (level <= 0 || strider == null || !strider.uuid().equals(vehicle.uuid())) {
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
    if (e.isCancelled() || e.cause() != TeleportCause.PLUGIN || to == null || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef strider = NetherKit.strider(player);
    boolean jumped = !e.from().sameWorld(to)
        || e.from().distanceSquared(to) >= getConfig().minimumJump * getConfig().minimumJump;
    if (strider != null && jumped) {
      fire(player, null, to, false, new Jump(strider, to));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Jump jump = context(Jump.class);
    if (jump == null) {
      return Outcome.MISSED;
    }
    double range = byLevel(getConfig().carryRangeByLevel, use.level());
    if (jump.strider().location().sameWorld(jump.to()) && jump.strider().location().distanceSquared(jump.to()) > range * range) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef strider = jump.strider();
    AdaptApi.scheduler().runEntity(strider, () -> strider.teleport(jump.to(), TeleportCause.PLUGIN)
        .thenAccept((Boolean moved) -> {
          if (Boolean.TRUE.equals(moved)) {
            AdaptApi.scheduler().runEntity(strider, () -> strider.addPassenger(player), 1);
          }
        }), 1);
    cue(jump.to(), FxCue.of(NetherDeclarations.Cues.GATE_LANDING), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.PORTAL, 16, 0.8D));
    return Outcome.INSTANT;
  }

  private record Jump(LivingRef strider, Loc to) {
  }

  @ConfigDescription("Rift Gate jumps made from a strider's back take the strider along.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest jump the strider is carried on, in blocks, at levels 1, 2 and 3.", impact = "Higher values bring the strider on longer gates.")
    double[] carryRangeByLevel = {64D, 128D, 256D};
    @ConfigDoc(value = "Shortest teleport that counts as a gate jump, in blocks.", impact = "Higher values ignore small nudges.")
    double minimumJump = 4D;
  }
}
