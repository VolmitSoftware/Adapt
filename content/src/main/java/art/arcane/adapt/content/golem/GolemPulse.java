package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * One short answer from a golem or node its owner just changed: the animus ring runs out under it with a chime, a
 * golem turns to look at its owner, and a node's icon swells once.
 */
public final class GolemPulse {
  private static final double REACH = 24D;
  private static final int LOOK_TICKS = 12;

  private GolemPulse() {
  }

  /** A rune or core went into or came out of {@code handle}'s golem. */
  public static void golem(GolemHandle handle, PlayerRef player) {
    Adaptation<?> owner = GolemancyRuntime.protectionPolicy().orElse(null);
    MobRef golem = handle.entity();
    if (owner == null || golem == null || !golem.isValid()) {
      return;
    }
    AdaptApi.scheduler().runEntity(golem, () -> {
      Loc at = golem.location();
      Loc eyes = player.isOnline() ? player.eyeLocation() : null;
      if (!golem.isValid() || eyes == null || !near(at, eyes)) {
        return;
      }
      chime(owner, at, player, 1.2F);
      GolemRings.edge(owner, at, player);
      if (golem.isAware()) {
        GolemActing.face(golem, eyes, LOOK_TICKS);
      }
    });
  }

  /** The node at {@code key} took a new channel. */
  public static void node(NodeKey key, PlayerRef player) {
    Adaptation<?> owner = GolemancyRuntime.protectionPolicy().orElse(null);
    WorldRef world = player.world();
    if (owner == null || world == null || !world.uid().equals(key.world())) {
      return;
    }
    BlockFace face = key.face();
    Loc cell = new Loc(world, key.x() + face.dx() + 0.5D, key.y() + face.dy(), key.z() + face.dz() + 0.5D);
    AdaptApi.scheduler().runAt(cell, () -> {
      Loc eyes = player.isOnline() ? player.eyeLocation() : null;
      if (eyes == null || !near(cell, eyes)) {
        return;
      }
      chime(owner, cell, player, 1.5F);
      GolemRings.edge(owner, cell, player);
      GolemancyRuntime.reveal().ifPresent(reveal -> reveal.pulseNode(player, key));
    });
  }

  private static void chime(Adaptation<?> owner, Loc at, PlayerRef player, float pitch) {
    Fx.now(owner, at, FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, pitch);
  }

  private static boolean near(Loc at, Loc eyes) {
    return at.sameWorld(eyes) && at.distanceSquared(eyes) <= REACH * REACH;
  }
}
