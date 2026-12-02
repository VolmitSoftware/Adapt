package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.internal.HostPlatform;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Ticks every thrown thing and bolt on the server thread. */
final class ProjectileRuntime {
    static final ProjectileRuntime INSTANCE = new ProjectileRuntime();

    /** Something the runtime moves each tick; false once it is finished. */
    interface Ticking {
        boolean tick();

        void discard();
    }

    private final List<Ticking> live = new ArrayList<>();
    private final AtomicBoolean hooked = new AtomicBoolean();

    private ProjectileRuntime() {
    }

    void start() {
        if (hooked.compareAndSet(false, true)) {
            ModHosts.onServerTick(server -> tick());
            ModHosts.onServerStopping(server -> clear());
        }
    }

    void add(Ticking ticking) {
        live.add(ticking);
    }

    void tick() {
        if (live.isEmpty()) {
            return;
        }
        List<Ticking> current = new ArrayList<>(live);
        for (Ticking ticking : current) {
            if (!ticking.tick()) {
                live.remove(ticking);
            }
        }
    }

    private void clear() {
        for (Ticking ticking : new ArrayList<>(live)) {
            ticking.discard();
        }
        live.clear();
    }

    /** A player's projectile may hurt only what protection lets that player hurt; other throwers are not limited. */
    static boolean mayHurt(@Nullable EntityRef actor, EntityRef target) {
        if (!(actor instanceof PlayerRef player)) {
            return true;
        }
        if (player.uuid().equals(target.uuid())) {
            return false;
        }
        HostPlatform platform = ModPlatform.platform();
        return platform != null && platform.protection().allowsDamage(player, target, null);
    }

    static Vec3 middle(EntityRef entity) {
        return entity.location().position().add(0.0D, entity.height() * 0.5D, 0.0D);
    }

    static int id(@Nullable EntityRef entity) {
        return entity == null ? -1 : entity.entityId();
    }
}
