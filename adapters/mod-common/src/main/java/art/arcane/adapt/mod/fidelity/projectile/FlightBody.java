package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** The entity a thrown thing, bolt or hook flies as; the flight state machine moves it each tick. */
public interface FlightBody {
    EntityRef entity();

    /** The world as this body collides with it. */
    Collider collider();

    /** The entity with this network id in the body's level. */
    @Nullable EntityRef entity(int entityId);

    /** Moves the body and syncs velocity and spin to watching clients. */
    void place(Vec3 position, Vec3 velocity, float spin);

    /** Comes to rest at {@code at}: a thrown block places itself or drops as an item when {@code place}. */
    void land(Vec3 at, boolean place);

    /** Holds {@code target} against the wall point {@code at}. */
    void pin(EntityRef target, Vec3 at);

    void discard();
}
