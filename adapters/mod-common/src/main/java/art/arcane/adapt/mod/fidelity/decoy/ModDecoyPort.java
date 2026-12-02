package art.arcane.adapt.mod.fidelity.decoy;

import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.ModRegistries;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Optional;

/** Decoys: an {@code adapt:decoy} entity with its owner's skin that lures hostile mobs. */
public final class ModDecoyPort implements DecoyPort {
    private final DecoyRuntime runtime = DecoyRuntime.INSTANCE;

    public ModDecoyPort() {
        runtime.start();
    }

    @Override
    public boolean available() {
        return ModRegistries.registered();
    }

    @Override
    public Optional<Decoy> spawn(PlayerRef owner, Loc at, DecoySpec spec) {
        if (!available() || owner == null || !owner.isOnline() || at == null || at.world() == null || spec == null) {
            return Optional.empty();
        }
        return runtime.spawn(owner, beside(owner, at), spec);
    }

    /** {@code at}, or a free spot behind or beside the owner when {@code at} would put the decoy inside them. */
    static Loc beside(PlayerRef owner, Loc at) {
        Loc self = owner.location();
        if (self == null || !self.sameWorld(at) || !DecoyMath.crowds(self.position(), at.position())) {
            return at;
        }
        WorldRef world = at.world();
        for (Vec3 offset : DecoyMath.besideOffsets(self.yaw())) {
            Loc spot = new Loc(world, self.x() + offset.x(), self.y(), self.z() + offset.z(), at.yaw(), at.pitch());
            BlockRef feet = world.blockAt(spot);
            if (feet.isPassable() && feet.relative(0, 1, 0).isPassable() && !feet.relative(0, -1, 0).isPassable()) {
                return spot;
            }
        }
        return at;
    }

    @Override
    public Optional<Decoy> of(EntityRef entity) {
        return entity == null ? Optional.empty() : runtime.of(ModRefs.entity(entity));
    }

    @Override
    public List<Decoy> owned(PlayerRef owner) {
        return owner == null ? List.of() : runtime.owned(owner.uuid());
    }
}
