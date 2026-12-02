package art.arcane.adapt.client.marks;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Adds a client-only entity to the client level. */
final class LevelEntities {
    private LevelEntities() {
    }

    static void add(ClientLevel level, Entity entity) {
        level.putNonPlayerEntity(entity.getId(), entity);
    }
}
