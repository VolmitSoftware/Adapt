package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemTeleport;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.reveal.RevealService;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * A golem sent somewhere by its owner travels inside its statue: the plates close round it and the cube rises away, the
 * golem moves while hidden, and at the far end the closed statue lands, rattles and bursts open round it.
 */
final class TeleportRite implements GolemTeleport.Show {
  private static final int UNVEIL_TICKS = 12;
  private static final double ON_OWNER = 1.2D;
  private static final double STEP = 2D;

  private final ContentComponent owner;

  TeleportRite(ContentComponent owner) {
    this.owner = owner;
  }

  @Override
  public CompletableFuture<Boolean> move(GolemHandle handle, Loc destination, Function<Loc, CompletableFuture<Boolean>> jump) {
    MobRef golem = handle.entity();
    PlayerRef player = AdaptApi.platform().host().player(handle.owner());
    if (player == null || !player.isOnline() || !StasisFx.displaysAllowed() || !AdaptApi.scheduler().owns(golem)
        || !golem.isValid() || golem.isInvisible()) {
      return jump.apply(destination);
    }
    PackShow show = PackRite.open(owner, player, golem, handle.body(), PackBeats.instant(), PackRite.Ending.DEPART);
    if (!(show instanceof PackRite)) {
      return jump.apply(destination);
    }
    Loc landing = landing(destination, player);
    boolean aware = golem.isAware();
    golem.setAware(false);
    CompletableFuture<Boolean> moved = new CompletableFuture<>();
    show.start();
    show.commit();
    show.sealed().whenComplete((Void ignored, Throwable sealFailure) -> StasisFx.onEntity(golem, () -> {
      if (!golem.isValid()) {
        show.failed();
        moved.complete(false);
        return;
      }
      jump.apply(landing).whenComplete((Boolean done, Throwable failure) -> StasisFx.onEntity(golem, () -> {
        golem.setAware(aware);
        if (failure != null || !Boolean.TRUE.equals(done) || !golem.isValid()) {
          show.failed();
        } else {
          show.packed(() -> {
          });
          arrive(golem, handle, player);
        }
        if (failure != null) {
          moved.completeExceptionally(failure);
        } else {
          moved.complete(Boolean.TRUE.equals(done));
        }
      }));
    }));
    return moved;
  }

  /**
   * Where the statue lands for a golem sent to {@code destination}: two steps ahead and to the right of its owner when
   * that is where the owner stands, in sight and out of their path, so the plates never close round the owner's own
   * view; else {@code destination} itself.
   */
  static Loc landing(Loc destination, PlayerRef owner) {
    Loc at = owner.location();
    double dx = destination.x() - at.x();
    double dz = destination.z() - at.z();
    Vec3 facing = at.direction();
    Vec3 flat = new Vec3(facing.x(), 0D, facing.z());
    if (!at.sameWorld(destination) || dx * dx + dz * dz > ON_OWNER * ON_OWNER || flat.length() < 1.0E-3D) {
      return destination;
    }
    Vec3 ahead = flat.normalize();
    Vec3 aside = new Vec3(ahead.x() - ahead.z(), 0D, ahead.z() + ahead.x()).normalize();
    Loc spot = destination.add(aside.multiply(STEP));
    BlockRef feet = destination.world().blockAt(spot.blockX(), spot.blockY(), spot.blockZ());
    boolean open = feet.isPassable() && feet.relative(BlockFace.UP).isPassable() && feet.relative(BlockFace.DOWN).isSolid();
    return open ? spot : destination;
  }

  private void arrive(MobRef golem, GolemHandle handle, PlayerRef player) {
    Loc at = golem.location();
    DeployRite statue = DeployRite.open(owner, player, handle.body(), GolemItems.dormantBlock(handle.body(), golem.weatheringStage(), false),
        at, PackRite.yawTo(at, player.location()));
    golem.setInvisible(false);
    statue.wake(golem);
    AdaptApi.scheduler().runEntity(golem, () -> GolemancyRuntime.reveal()
        .ifPresent((RevealService reveal) -> reveal.unveil(golem.uuid(), player)), UNVEIL_TICKS);
  }
}
