package art.arcane.adapt.mod.event.entity;

import net.minecraft.world.entity.Entity;

/**
 * The toss a hoglin or zoglin is about to give its target. The legacy Mixin processor rejects injectors in the
 * HoglinBase interface, so the beast marks the throw around its call and the target's next push claims it.
 */
public final class HoglinThrows {
    private static Entity beast;
    private static Entity target;

    private HoglinThrows() {
    }

    public static void open(Entity thrower, Entity thrown) {
        beast = thrower;
        target = thrown;
    }

    public static void close() {
        beast = null;
        target = null;
    }

    /** The beast throwing this entity, cleared on read so the push that follows passes through; null otherwise. */
    public static Entity claim(Entity pushed) {
        if (target == null || target != pushed) {
            return null;
        }
        Entity thrower = beast;
        close();
        return thrower;
    }
}
