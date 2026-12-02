package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/**
 * What declared blocks and item components do on the running platform. Every method reports false or empty unless
 * the platform has registered content.
 */
@ApiStatus.Internal
public interface DeclaredContent {
  DeclaredContent NONE = new DeclaredContent() {
  };

  static DeclaredContent current() {
    return Engine.port(DeclaredContent.class, NONE);
  }

  /** Whether declared content is registered game content here. */
  default boolean registered() {
    return false;
  }

  default <D> boolean placeBlock(CustomBlock.Definition<D> definition, BlockRef block, int lifetimeTicks) {
    return false;
  }

  default boolean isBlock(CustomBlock.Definition<?> definition, BlockRef block) {
    return false;
  }

  default boolean setBlockState(CustomBlock.Definition<?> definition, BlockRef block, String property, int value) {
    return false;
  }

  default <D> Optional<D> readBlock(CustomBlock.Definition<D> definition, BlockRef block) {
    return Optional.empty();
  }

  default <D> boolean writeBlock(CustomBlock.Definition<D> definition, BlockRef block, D data) {
    return false;
  }

  default boolean removeBlock(CustomBlock.Definition<?> definition, BlockRef block) {
    return false;
  }

  default <D> Optional<D> readComponent(ItemComponent.Definition<D> definition, ItemRef item) {
    return Optional.empty();
  }

  default <D> boolean writeComponent(ItemComponent.Definition<D> definition, ItemRef item, D data) {
    return false;
  }

  default boolean removeComponent(ItemComponent.Definition<?> definition, ItemRef item) {
    return false;
  }
}
