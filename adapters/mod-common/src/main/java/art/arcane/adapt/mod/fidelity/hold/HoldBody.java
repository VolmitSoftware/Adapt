package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Vec3;

/** The hold anchor one hold rides: it carries the held creature and sits at the holder's hand. */
public interface HoldBody {
    EntityRef entity();

    /** Seats {@code target} on the anchor; false when the target cannot ride. */
    boolean seat(EntityRef target);

    /** Moves the anchor so the held thing's middle is at {@code hand}. */
    void moveTo(Vec3 hand);

    /** Sends the struggle value the anchor syncs to watching clients. */
    void struggle(float value);

    /** Lets the seated creature off without moving it. */
    void unseat();

    void discard();
}
