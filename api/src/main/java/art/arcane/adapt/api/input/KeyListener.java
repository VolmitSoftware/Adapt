package art.arcane.adapt.api.input;

import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Experimental
@FunctionalInterface
public interface KeyListener {
  void key(PlayerRef player, KeyEdge edge);
}
