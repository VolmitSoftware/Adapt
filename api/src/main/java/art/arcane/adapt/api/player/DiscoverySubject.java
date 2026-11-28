package art.arcane.adapt.api.player;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** The live subject of a discovery. Saved discoveries retain only the key. */
@ApiStatus.Experimental
public sealed interface DiscoverySubject {
  DiscoveryKind kind();

  record Block(Loc location) implements DiscoverySubject {
    public Block {
      Objects.requireNonNull(location, "location");
    }

    @Override
    public DiscoveryKind kind() {
      return DiscoveryKind.BLOCK;
    }
  }

  record Item(ItemRef stack) implements DiscoverySubject {
    public Item {
      Objects.requireNonNull(stack, "stack");
    }

    @Override
    public DiscoveryKind kind() {
      return DiscoveryKind.ITEM;
    }
  }

  record Mob(EntityRef entity) implements DiscoverySubject {
    public Mob {
      Objects.requireNonNull(entity, "entity");
    }

    @Override
    public DiscoveryKind kind() {
      return DiscoveryKind.MOB;
    }
  }
}
