package art.arcane.adapt.fabric.client;

import art.arcane.adapt.mod.registry.block.AdaptBlock;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

/** Before 26.x a block draws in the solid layer unless told otherwise: glass stand-ins draw translucent, the rest cutout. */
final class FabricBlockLayers {
    private FabricBlockLayers() {
    }

    static void register() {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof AdaptBlock adapt) {
                Block fallback = AdaptBlock.fallback(adapt.definition());
                boolean translucent = fallback != null && ItemBlockRenderTypes.getChunkRenderType(fallback.defaultBlockState()) == RenderType.translucent();
                BlockRenderLayerMap.INSTANCE.putBlock(block, translucent ? RenderType.translucent() : RenderType.cutout());
            }
        }
    }
}
