package art.arcane.adapt.mod.fidelity.decoy;

import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyHit;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.mod.registry.entity.AdaptDecoy;
import art.arcane.adapt.mod.registry.entity.DecoyDress;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** One live decoy on a mod server. */
final class ModDecoy implements Decoy {
    private final DecoyRuntime runtime;
    private final AdaptDecoy handle;
    private final PlayerRef owner;
    private final DecoySpec spec;
    private final Vec3 home;
    private final Map<UUID, Integer> lastStrike = new HashMap<>();
    private EntityRef entity;
    private List<MobRef> lured = List.of();
    private int age;
    private int extra;
    private int hits;
    private boolean active = true;

    ModDecoy(DecoyRuntime runtime, AdaptDecoy handle, PlayerRef owner, DecoySpec spec, Vec3 home) {
        this.runtime = runtime;
        this.handle = handle;
        this.owner = owner;
        this.spec = spec;
        this.home = home;
    }

    void bind(EntityRef ref) {
        this.entity = ref;
    }

    @Override
    public EntityRef entity() {
        return entity;
    }

    @Override
    public PlayerRef owner() {
        return owner;
    }

    @Override
    public DecoySpec spec() {
        return spec;
    }

    @Override
    public boolean active() {
        return active;
    }

    @Override
    public int ageTicks() {
        return age;
    }

    @Override
    public void extend(int ticks) {
        extra += ticks;
    }

    @Override
    public void remove() {
        runtime.end(this);
    }

    @Override
    public boolean useItem(Hand hand, int ticks) {
        if (!active || hand == null || ticks <= 0) {
            return false;
        }
        handle.useItem(hand == Hand.MAIN_HAND ? 1 : 2, ticks);
        return true;
    }

    @Override
    public void stopUsingItem() {
        if (active) {
            handle.useItem(0, 0);
        }
    }

    @Override
    public void steer(art.arcane.adapt.platform.value.Vec3 stride, float yaw, float pitch) {
        if (active) {
            handle.steer(new Vec3(stride.x(), 0.0D, stride.z()), yaw, pitch);
        }
    }

    @Override
    public boolean swing(Hand hand) {
        if (!active || hand == null) {
            return false;
        }
        handle.swing(hand == Hand.MAIN_HAND ? 1 : 2);
        return true;
    }

    @Override
    public boolean pose(DecoySpec.Pose pose) {
        if (!active || pose == null) {
            return false;
        }
        handle.look(pose.ordinal(), handle.tint());
        return true;
    }

    @Override
    public boolean tint(@Nullable Rgb tint) {
        if (!active) {
            return false;
        }
        handle.tint(tint == null ? -1 : tint.packed());
        return true;
    }

    @Override
    public boolean coat(@Nullable Id block) {
        if (!active) {
            return false;
        }
        handle.dress(handle.dress().withCoat(block == null ? "" : block.toString()));
        return true;
    }

    @Override
    public boolean hold(Hand hand, @Nullable Id item) {
        if (!active || hand == null) {
            return false;
        }
        DecoyDress dress = handle.dress().withHeld(hand == Hand.MAIN_HAND ? 1 : 2, item == null ? "" : item.toString());
        handle.dress(dress);
        return true;
    }

    AdaptDecoy handle() {
        return handle;
    }

    Vec3 home() {
        return home;
    }

    int age() {
        return ++age;
    }

    boolean expired() {
        return DecoyMath.expired(age, spec.lifetimeTicks(), extra);
    }

    @Override
    public List<MobRef> lured() {
        return lured;
    }

    void lured(List<MobRef> mobs) {
        this.lured = List.copyOf(mobs);
    }

    boolean mayStrike(UUID mob) {
        if (!DecoyMath.mayStrike(age, lastStrike.get(mob))) {
            return false;
        }
        lastStrike.put(mob, age);
        return true;
    }

    void hit(@Nullable EntityRef attacker, double damage) {
        if (!active) {
            return;
        }
        hits++;
        boolean broken = DecoyMath.breaks(hits, spec.hitsToBreak());
        Consumer<DecoyHit> onHit = spec.onHit();
        if (onHit != null) {
            onHit.accept(new DecoyHit(this, attacker, damage, broken));
        }
        if (broken) {
            runtime.end(this);
        }
    }

    boolean close() {
        if (!active) {
            return false;
        }
        active = false;
        return true;
    }
}
