package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Architect leading Golemancy, second ability: your golems ride the Elevators you built, so a golem standing on one
 * goes up or down the column to the elevator on its home floor and can work every floor of your tower.
 */
public final class GolemStairwell extends PairAbility<GolemStairwell.Config> {
  private final PlacedBlocks elevators = new PlacedBlocks(64);

  public GolemStairwell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("note_block"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().distanceByLevel, level), 1);
    statLore(v, byLevel(getConfig().golemsByLevel, level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (Elevators.isElevatorItem(e.itemInHand()) && getActiveLevel(e.player()) > 0) {
      elevators.record(e.player(), e.block());
    }
  }

  @Override
  public void onTick() {
    if (elevators.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return Outcome.MISSED;
    }
    int rides = byLevel(getConfig().golemsByLevel, use.level());
    int distance = byLevel(getConfig().distanceByLevel, use.level());
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      if (rides <= 0) {
        break;
      }
      if (golem == null || !golem.isValid() || handle.isDormant() || !golem.isOnGround()) {
        continue;
      }
      BlockRef from = Elevators.under(elevators, golem.world().blockAt(golem.location()), owner.uuid());
      BlockRef to = from == null ? null : destination(from, handle, owner, distance);
      if (to != null) {
        Loc arrive = new Loc(golem.world(), to.x() + 0.5D, to.y() + 1D, to.z() + 0.5D,
            golem.location().yaw(), golem.location().pitch());
        AdaptApi.scheduler().runEntity(golem, () -> golem.teleport(arrive, TeleportCause.PLUGIN));
        cue(arrive, FxCue.of(ArchitectDeclarations.Cues.GOLEM_LIFT), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) -> fallback.burst(Particles.PORTAL, 8, 0.4D));
        rides--;
      }
    }
    return rides < byLevel(getConfig().golemsByLevel, use.level()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** The elevator in the same column, within {@code distance}, nearest the golem's home height; null when already there. */
  private @Nullable BlockRef destination(BlockRef from, GolemHandle handle, PlayerRef owner, int distance) {
    GolemAnchor home = handle.state().home();
    if (home == null || Math.abs(home.y() - from.y()) <= 2) {
      return null;
    }
    int step = home.y() > from.y() ? 1 : -1;
    BlockRef best = null;
    for (int d = 1; d <= distance; d++) {
      BlockRef next = from.relative(0, d * step, 0);
      if (elevators.placedBy(next, owner.uuid())) {
        best = next;
        if (Math.abs(home.y() - next.y()) <= 2) {
          break;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Your golems ride your Elevators toward their home floor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest apart two of your elevators can be for a golem ride at levels 1, 2 and 3, in blocks.", impact = "Higher values carry golems up taller towers.")
    int[] distanceByLevel = {8, 16, 24};
    @ConfigDoc(value = "Golems carried per round at levels 1, 2 and 3.", impact = "Higher values move more golems at once.")
    int[] golemsByLevel = {1, 2, 3};
  }
}
