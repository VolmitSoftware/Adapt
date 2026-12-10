package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A golem's home chest as abilities outside its work loop read it. Access is only checked when the chest is linked and
 * can be lost later, so every read checks again that the online owner may still open it.
 */
public final class GolemHomeChest {
  private GolemHomeChest() {
  }

  /** The home chest block in a loaded chunk that the golem's online owner may still open, else null. */
  public static @Nullable BlockRef block(GolemHandle golem) {
    GolemAnchor anchor = golem.state().homeChest();
    WorldRef world = anchor == null ? null : AdaptApi.platform().host().world(anchor.world());
    if (world == null || !world.isChunkLoaded(anchor.x() >> 4, anchor.z() >> 4)) {
      return null;
    }
    UUID ownerId = golem.owner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    BlockRef block = world.blockAt(anchor.x(), anchor.y(), anchor.z());
    if (block == null || owner == null || !GolemancyRuntime.protectionPolicy()
        .map((Adaptation<?> policy) -> policy.canAccessChest(owner, block.location())).orElse(false)) {
      return null;
    }
    return block;
  }

  /** The inventory of {@link #block}, or null when there is none or it may not be opened. */
  public static @Nullable InventoryRef inventory(GolemHandle golem) {
    BlockRef block = block(golem);
    return block == null ? null : block.container();
  }
}
