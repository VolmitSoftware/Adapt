package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Architect leading Rift, first ability: your two newest Elevators that do not share a column link, however far apart
 * in one world, and sneaking on one blinks you to the other, keeping your facing.
 */
public final class FarElevator extends PairAbility<FarElevator.Config> {
  private final PlacedBlocks elevators = new PlacedBlocks(2);
  private Subscription descendKey = Subscription.NONE;

  public FarElevator(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().distanceByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (Elevators.isElevatorItem(e.itemInHand()) && getActiveLevel(e.player()) > 0) {
      elevators.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && BindingRoute.vanilla(e.player(), ArchitectDeclarations.BIND_ELEVATOR_DOWN)) {
      descend(e.player());
    }
  }

  @Override
  protected void onRuntimeActivated() {
    descendKey = BindingRoute.on(this, ArchitectDeclarations.BIND_ELEVATOR_DOWN, this::descend);
  }

  @Override
  public void unregister() {
    descendKey.cancel();
    descendKey = Subscription.NONE;
    super.unregister();
  }

  private void descend(PlayerRef player) {
    if (elevators.isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef from = Elevators.under(elevators, player.world().blockAt(player.location()), player.uuid());
    if (from != null) {
      fire(player, null, from.center(), false, from);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef from = context(BlockRef.class);
    PlayerRef player = use.player();
    BlockRef to = from == null ? null : partner(player, from, byLevel(getConfig().distanceByLevel, use.level()));
    if (to == null || !to.relative(BlockFace.UP).isPassable() || !to.relative(BlockFace.UP, 2).isPassable()) {
      return Outcome.MISSED;
    }
    Loc facing = player.location();
    Loc arrive = new Loc(to.world(), to.x() + 0.5D, to.y() + 1D, to.z() + 0.5D, facing.yaw(), facing.pitch());
    cue(player.location(), FxCue.of(ArchitectDeclarations.Cues.RIFT_SEAM), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.PORTAL, 16, 0.6D));
    player.teleport(arrive, TeleportCause.PLUGIN);
    cue(arrive, FxCue.of(ArchitectDeclarations.Cues.RIFT_SEAM), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .burst(Particles.REVERSE_PORTAL, 16, 0.6D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  private @Nullable BlockRef partner(PlayerRef player, BlockRef from, int distance) {
    List<BlockRef> pair = elevators.recent(player.uuid(), Long.MAX_VALUE);
    for (BlockRef other : pair) {
      if (other.equals(from) || (other.x() == from.x() && other.z() == from.z())) {
        continue;
      }
      if (other.world().equals(from.world()) && other.center().distanceSquared(from.center()) <= (double) distance * distance) {
        return other;
      }
    }
    return null;
  }

  @ConfigDescription("Your two newest Elevators in different columns link as a pair you blink between.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest apart a linked pair can be at levels 1, 2 and 3, in blocks.", impact = "Higher values link elevators farther apart.")
    int[] distanceByLevel = {32, 64, 128};

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
