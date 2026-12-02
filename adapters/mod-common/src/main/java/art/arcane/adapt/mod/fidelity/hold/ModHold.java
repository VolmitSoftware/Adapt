package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** One live hold on a mod server. */
final class ModHold implements Hold {
    private final HoldRuntime runtime;
    private final @Nullable LivingRef holder;
    private final @Nullable Loc fixed;
    private final @Nullable EntityRef target;
    private final @Nullable BlockStateRef block;
    private final HoldSpec spec;
    private final HoldBody body;
    private final double mass;
    private final double maxMass;
    private final int limitTicks;
    private final Set<UUID> passed = new HashSet<>();
    private final Set<UUID> told = new HashSet<>();
    private final boolean restoreAware;
    private int ticks;
    private int taps;
    private float struggle;
    private boolean active = true;

    ModHold(HoldRuntime runtime, @Nullable LivingRef holder, @Nullable Loc fixed, @Nullable EntityRef target,
            @Nullable BlockStateRef block, HoldSpec spec, HoldBody body, double mass, double maxMass, int limitTicks,
            boolean restoreAware) {
        this.runtime = Objects.requireNonNull(runtime, "runtime");
        if ((holder == null) == (fixed == null)) {
            throw new IllegalArgumentException("a hold has a holder or a fixed point");
        }
        this.holder = holder;
        this.fixed = fixed;
        this.target = target;
        this.block = block;
        this.spec = Objects.requireNonNull(spec, "spec");
        this.body = Objects.requireNonNull(body, "body");
        this.mass = mass;
        this.maxMass = maxMass;
        this.limitTicks = limitTicks;
        this.restoreAware = restoreAware;
    }

    @Override
    public EntityRef holder() {
        return holder != null ? holder : body.entity();
    }

    @Override
    public Optional<Loc> fixedAt() {
        return Optional.ofNullable(fixed);
    }

    /** The living holder; null for a fixed hold. */
    @Nullable LivingRef holderOrNull() {
        return holder;
    }

    @Nullable Loc fixedOrNull() {
        return fixed;
    }

    @Override
    public Optional<EntityRef> target() {
        return Optional.ofNullable(target);
    }

    @Override
    public boolean isBlock() {
        return block != null;
    }

    @Override
    public double mass() {
        return mass;
    }

    @Override
    public int heldTicks() {
        return ticks;
    }

    @Override
    public boolean active() {
        return active;
    }

    @Override
    public void release(Vec3 throwVelocity) {
        runtime.end(this, HoldEnd.Reason.THROWN, Objects.requireNonNull(throwVelocity, "throwVelocity"));
    }

    @Override
    public void drop() {
        runtime.end(this, HoldEnd.Reason.DROPPED, null);
    }

    @Nullable EntityRef targetOrNull() {
        return target;
    }

    @Nullable BlockStateRef block() {
        return block;
    }

    HoldSpec spec() {
        return spec;
    }

    HoldBody body() {
        return body;
    }

    double maxMass() {
        return maxMass;
    }

    int limitTicks() {
        return limitTicks;
    }

    boolean restoreAware() {
        return restoreAware;
    }

    int tick() {
        return ++ticks;
    }

    int tap() {
        return ++taps;
    }

    float struggle() {
        return struggle;
    }

    void struggle(float value) {
        this.struggle = value;
    }

    /** Marks the hold over; false when it already was. */
    boolean close() {
        if (!active) {
            return false;
        }
        active = false;
        return true;
    }

    /** Entities the held target has already been carried through. */
    Set<UUID> passed() {
        return passed;
    }

    /** The viewers a frame of this hold went to; the end goes to them all. */
    Set<UUID> told() {
        return told;
    }
}
