package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.ModRegistries;
import art.arcane.adapt.mod.registry.entity.AdaptThrownItem;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/** Thrown items and blocks as the thrown item and thrown block entities. */
public final class ModThrownPort implements ThrownPort {
    private static final double RECALL_SPEED = 1.2D;
    private static final double RECALL_LIFT = 0.25D;

    private final ProjectileRuntime runtime = ProjectileRuntime.INSTANCE;

    public ModThrownPort() {
        AdaptThrownItem.install();
        runtime.start();
    }

    @Override
    public boolean available() {
        return FlightBodies.thrownReady() && ModRegistries.registered();
    }

    @Override
    public Optional<Thrown> throwItem(EntityRef thrower, ItemRef item, Loc from, Vec3 velocity, ThrownSpec spec) {
        if (!available() || thrower == null || item == null || from == null || velocity == null) {
            return Optional.empty();
        }
        return FlightBodies.item(item, from, spec.style(), spec.keeps()).map(body -> start(body, thrower, from, velocity, spec, false));
    }

    @Override
    public Optional<Thrown> throwBlock(EntityRef thrower, BlockStateRef block, Loc from, Vec3 velocity,
                                       ThrownSpec spec) {
        if (block == null) {
            return Optional.empty();
        }
        return throwBlocks(thrower, List.of(block), List.of(Vec3.ZERO), from, velocity, spec);
    }

    @Override
    public Optional<Thrown> throwBlocks(EntityRef thrower, List<BlockStateRef> blocks, List<Vec3> offsets, Loc from,
                                        Vec3 velocity, ThrownSpec spec) {
        if (!available() || thrower == null || blocks == null || offsets == null || blocks.isEmpty()
                || blocks.size() != offsets.size() || from == null || velocity == null) {
            return Optional.empty();
        }
        return FlightBodies.blocks(List.copyOf(blocks), List.copyOf(offsets), from, spec.style(), spec.keeps())
                .map(body -> start(body, thrower, from, velocity, spec, true));
    }

    private Thrown start(FlightBody body, EntityRef thrower, Loc from, Vec3 velocity, ThrownSpec spec, boolean block) {
        ThrownFlight flight = new ThrownFlight(spec, from.position(), velocity, ProjectileRuntime.id(thrower));
        ModThrown thrown = new ModThrown(body, flight, spec, thrower, block);
        body.place(from.position(), velocity, 0.0F);
        runtime.add(thrown);
        return thrown;
    }

    @Override
    public Optional<Thrown> throwEntity(EntityRef thrower, EntityRef body, Vec3 velocity, ThrownSpec spec) {
        if (!available() || thrower == null || body == null || !body.isValid() || velocity == null || spec == null) {
            return Optional.empty();
        }
        Loc from = body.location();
        Optional<Thrown> started = FlightBodies.item(ModRefs.item(ItemStack.EMPTY), from, spec.style(), null)
                .map(flightBody -> start(flightBody, thrower, from, velocity, spec, false));
        if (started.isEmpty()) {
            return started;
        }
        ModThrown thrown = (ModThrown) started.get();
        if (!thrown.carryBody(body)) {
            thrown.remove();
            return Optional.empty();
        }
        return started;
    }

    @Override
    public Optional<Thrown> recallItem(ItemEntityRef item, EntityRef to, ThrownSpec spec) {
        if (!available() || item == null || !item.isValid() || to == null || !to.isValid() || spec == null
                || !item.world().equals(to.world())) {
            return Optional.empty();
        }
        ItemRef carried = item.item();
        Loc from = item.location();
        Vec3 toward = ProjectileRuntime.middle(to).subtract(from.position());
        double distance = toward.length();
        if (carried == null || carried.isEmpty() || distance < 1.0E-3D) {
            return Optional.empty();
        }
        Vec3 velocity = toward.multiply(RECALL_SPEED / distance).add(0.0D, RECALL_LIFT, 0.0D);
        Optional<Thrown> thrown = throwItem(to, carried, from.add(0.0D, 0.2D, 0.0D), velocity, spec);
        thrown.ifPresent((Thrown flight) -> {
            item.remove();
            ((ModThrown) flight).returnHome();
        });
        return thrown;
    }
}
