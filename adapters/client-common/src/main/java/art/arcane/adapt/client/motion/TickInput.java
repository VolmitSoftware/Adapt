package art.arcane.adapt.client.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.client.input.BindingKeys;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.player.LocalPlayer;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The keys of one client tick as a kernel reads them, remembering which bindings the kernel asked about. */
final class TickInput implements MotionInput {
    private final Vec3 look;
    private final float forward;
    private final float strafe;
    private final long tick;
    private final boolean sneakSwallowed;
    private final Set<Id> asked = new LinkedHashSet<>();

    /** {@code sneakSwallowed} when this tick's Sneak release ended a gravity Shift hold, so no kernel sees it. */
    TickInput(LocalPlayer player, long tick, boolean sneakSwallowed) {
        net.minecraft.world.phys.Vec3 angle = player.getLookAngle();
        this.look = new Vec3(angle.x, angle.y, angle.z);
        this.forward = player.zza;
        this.strafe = player.xxa;
        this.tick = tick;
        this.sneakSwallowed = sneakSwallowed;
    }

    void begin() {
        asked.clear();
    }

    List<Id> asked() {
        return List.copyOf(asked);
    }

    @Override
    public boolean down(VanillaAction action) {
        return BindingKeys.down(action);
    }

    @Override
    public boolean pressed(VanillaAction action) {
        return BindingKeys.pressed(action);
    }

    @Override
    public boolean released(VanillaAction action) {
        if (action == VanillaAction.SNEAK && sneakSwallowed) {
            return false;
        }
        return BindingKeys.released(action);
    }

    @Override
    public boolean down(Id binding) {
        asked.add(binding);
        return BindingKeys.down(binding);
    }

    @Override
    public boolean pressed(Id binding) {
        asked.add(binding);
        return BindingKeys.pressed(binding);
    }

    @Override
    public boolean released(Id binding) {
        asked.add(binding);
        return BindingKeys.released(binding);
    }

    @Override
    public boolean following(Id binding) {
        asked.add(binding);
        return BindingKeys.following(binding);
    }

    @Override
    public float forward() {
        return forward;
    }

    @Override
    public float strafe() {
        return strafe;
    }

    @Override
    public Vec3 look() {
        return look;
    }

    @Override
    public long tick() {
        return tick;
    }
}
