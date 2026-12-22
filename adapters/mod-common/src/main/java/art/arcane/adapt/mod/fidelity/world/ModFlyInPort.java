package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.UUID;

/** Fly-in frames to clients in range, or to the one viewer a spec names; the client draws them as real item models. */
public final class ModFlyInPort implements FlyInPort {
    private static final int MAX_SPRITES = 16;
    private static final int XP_PER_ORB = 4;
    private static final Id ORB = Id.of("minecraft", "experience_bottle");

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean fly(ItemRef item, Loc from, EntityRef to, FlyInSpec spec) {
        if (item == null || item.isEmpty() || to == null || !to.isValid()) {
            return false;
        }
        return send(item.type(), from, to.location(), to.entityId(), spec, 0);
    }

    @Override
    public boolean fly(ItemRef item, Loc from, Loc to, FlyInSpec spec) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        return send(item.type(), from, to, FxFrame.NO_ENTITY, spec, 0);
    }

    @Override
    public boolean flyBlock(BlockStateRef block, Loc from, Loc to, FlyInSpec spec) {
        if (block == null || block.isAir()) {
            return false;
        }
        Item item = ModRefs.state(block).getBlock().asItem();
        if (item == Items.AIR) {
            return false;
        }
        return send(ModConversions.id(BuiltInRegistries.ITEM.getKey(item)), from, to, FxFrame.NO_ENTITY, spec, 0);
    }

    @Override
    public boolean flyExperience(int experience, Loc from, EntityRef to, FlyInSpec spec) {
        if (experience <= 0 || to == null || !to.isValid()) {
            return false;
        }
        return send(ORB, from, to.location(), to.entityId(), spec, experience);
    }

    private static boolean send(Id item, Loc from, Loc to, int toEntityId, FlyInSpec spec, int experience) {
        if (item == null || from == null || to == null || !from.sameWorld(to)) {
            return false;
        }
        FlyInSpec pace = spec == null ? FlyInSpec.SINGLE : spec;
        int wanted = experience > 0 && pace.count() <= 1 ? 1 + (experience / XP_PER_ORB) : pace.count();
        int count = Math.max(1, Math.min(MAX_SPRITES, wanted));
        double arc = Double.isFinite(pace.arc()) ? pace.arc() : 0.0D;
        FxFrame.FlyIn frame = new FxFrame.FlyIn(item, count, from.position(), to.position(), toEntityId,
                Math.max(1, pace.travelTicks()), arc, pace.arriveSound(), experience, pace.end(), pace.orientation());
        UUID viewer = pace.viewer();
        if (viewer == null) {
            WorldUiViewers.send(from, WorldUiViewers.RANGE, frame, FxPriority.TRANSITION);
            return true;
        }
        PlayerRef player = ModRefs.cachedPlayer(viewer);
        if (!WorldUiViewers.draws(player)) {
            return false;
        }
        FidelityChannels.send(viewer, frame, FxPriority.TRANSITION);
        return true;
    }
}
