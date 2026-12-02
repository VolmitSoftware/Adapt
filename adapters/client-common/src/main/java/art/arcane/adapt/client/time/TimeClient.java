package art.arcane.adapt.client.time;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.world.ModTimePort;
import art.arcane.adapt.mod.fidelity.world.TickScaleLedger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Paces entity and block animation to synced tick scales. */
public final class TimeClient {
    private static final TickScaleLedger<Integer> ENTITIES = new TickScaleLedger<>(ModTimePort.MAX_FACTOR);
    private static ClientLevel level;
    private static boolean nested;

    private TimeClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        reset();
    }

    /** Applies a {@code TickScale} frame; a factor of 1 ends the scale. */
    public static void scale(FxFrame.TickScale frame) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == null) {
            return;
        }
        bind(current);
        if (frame.factor() == 1.0D) {
            ENTITIES.clear(frame.entityId());
        } else {
            ENTITIES.set(frame.entityId(), frame.factor(), frame.ticks());
        }
    }

    public static double factor(int entityId) {
        return ENTITIES.factor(entityId);
    }

    /** Called at the head of each client entity tick; true skips the tick. */
    public static boolean tickEntity(ClientLevel current, Entity entity) {
        if (nested || ENTITIES.isEmpty()) {
            return false;
        }
        bind(current);
        int id = entity.getId();
        if (!ENTITIES.scaled(id)) {
            return false;
        }
        int runs = ENTITIES.advance(id);
        if (runs <= 0) {
            // A skipped tick still closes the last step, or every frame would replay it from its start.
            entity.setOldPosAndRot();
            if (entity instanceof LivingEntity living) {
                living.yBodyRotO = living.yBodyRot;
                living.yHeadRotO = living.yHeadRot;
            }
            return true;
        }
        if (runs > 1) {
            nested = true;
            try {
                for (int index = 1; index < runs && !entity.isRemoved(); index++) {
                    current.tickNonPassenger(entity);
                }
            } finally {
                nested = false;
            }
        }
        return entity.isRemoved();
    }

    public static void reset() {
        ENTITIES.clear();
        level = null;
    }

    private static void bind(ClientLevel current) {
        if (level != current) {
            ENTITIES.clear();
            level = current;
        }
    }
}
