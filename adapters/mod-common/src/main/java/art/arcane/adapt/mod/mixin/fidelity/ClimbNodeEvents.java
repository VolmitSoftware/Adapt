package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.mob.ModNavigationPort;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds up and down nodes through climbable blocks for mobs the navigation port lets climb. */
@Mixin(WalkNodeEvaluator.class)
public abstract class ClimbNodeEvents extends NodeEvaluator {
    @Inject(method = "getNeighbors", at = @At("RETURN"), cancellable = true)
    private void adapt$climbNodes(Node[] neighbors, Node pos, CallbackInfoReturnable<Integer> callback) {
        if (!ModNavigationPort.climbs(mob) || currentContext == null) {
            return;
        }
        int count = callback.getReturnValueI();
        double height = mob.getBbHeight();
        for (int step = -1; step <= 1; step += 2) {
            if (count >= neighbors.length) {
                break;
            }
            BlockPos at = new BlockPos(pos.x, pos.y + step, pos.z);
            if (!ModNavigationPort.climbable(currentContext.level(), at, height)) {
                continue;
            }
            Node node = getNode(at.getX(), at.getY(), at.getZ());
            if (node.closed) {
                continue;
            }
            node.type = PathType.WALKABLE;
            node.costMalus = Math.max(0.0F, node.costMalus);
            neighbors[count++] = node;
        }
        callback.setReturnValue(count);
    }
}
