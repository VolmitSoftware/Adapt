package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Rift, first ability: an air dash aimed into a thin wall passes through it and comes out on the far
 * side, when there is room to stand there.
 */
public final class PhaseDash extends PairAbility<PhaseDash.Config> {
  private static final Id CUE_PHASE = Id.adapt("agility/phase_dash");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Map<UUID, Boolean> phased = playerState();

  public PhaseDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().thicknessByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0 && !phased.containsKey(player.uuid());
  }

  private void onDash(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!phased.isEmpty() && e.player().isOnGround()) {
      phased.remove(e.player().uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 thrown = player.velocity();
    Vec3 direction = thrown.withY(0D);
    if (direction.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    Loc side = farSide(player, direction.normalize(), byLevel(getConfig().thicknessByLevel, use.level()));
    Loc far = side == null ? null : RiftBlink.admitPredicted(this, player, from, side);
    if (far == null) {
      return Outcome.MISSED;
    }
    phased.put(player.uuid(), true);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    double speed = Math.max(0.4D, direction.length());
    int ticks = (int) Math.ceil(from.distance(far) / speed) + 2;
    if (MotionPush.phase(player, new Vec3(direction.x(), Math.max(0D, thrown.y()), direction.z()), ticks)) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && !player.world().blockAt(player.location()).isPassable()) {
          player.teleport(far, TeleportCause.PLUGIN);
        }
      }, ticks + 1L);
    } else {
      RiftTeleports.phasing(player, far);
      player.teleport(far, TeleportCause.PLUGIN).thenRun(() -> MotionPush.velocity(player, thrown));
    }
    Vec3 path = far.position().subtract(from.position());
    cue(from, new FxCue(CUE_PHASE, AgilityMoves.args(this).number("dx", path.x()).number("dy", path.y()).number("dz", path.z())
        .build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.PORTAL, 12, 0.4D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  /** The first safe spot past a wall no thicker than {@code thickness} straight ahead, or null. */
  private @Nullable Loc farSide(PlayerRef player, Vec3 direction, int thickness) {
    Loc at = player.location();
    int solid = 0;
    boolean entered = false;
    for (int step = 1; step <= thickness + getConfig().searchAhead; step++) {
      Loc probe = at.add(direction.multiply(step));
      boolean blocked = !probe.world().blockAt(probe).isPassable() || !probe.world().blockAt(probe.add(0D, 1D, 0D)).isPassable();
      if (blocked) {
        entered = true;
        if (++solid > thickness) {
          return null;
        }
      } else if (entered) {
        return RiftBlinkPath.isSafeDestination(probe, player.height()) ? probe : null;
      } else if (step > getConfig().searchAhead) {
        return null;
      }
    }
    return null;
  }

  @ConfigDescription("An air dash into a thin wall phases through to the far side, once per airtime.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Thickest wall a dash passes at levels 1, 2 and 3, in blocks.", impact = "Higher values phase through thicker walls.")
    int[] thicknessByLevel = {1, 2, 3};
    @ConfigDoc(value = "How far ahead a wall may start and still be phased, in blocks.", impact = "Higher values phase walls further away.")
    int searchAhead = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
