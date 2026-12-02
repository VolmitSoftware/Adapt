package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Where a sweep first touched something: a creature by entity id, or a block face with its outward normal. */
public record Contact(Vec3 point, Vec3 normal, int entityId, @Nullable BlockPos block) {
    public static Contact entity(Vec3 point, int entityId) {
        return new Contact(point, Vec3.ZERO, entityId, null);
    }

    public static Contact block(Vec3 point, Vec3 normal, BlockPos block) {
        return new Contact(point, normal, -1, block);
    }

    public boolean isEntity() {
        return entityId >= 0;
    }
}
