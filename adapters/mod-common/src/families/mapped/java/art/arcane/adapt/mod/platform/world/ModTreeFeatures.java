package art.arcane.adapt.mod.platform.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

/** Places a registered tree feature by id, clearing a sapling at the origin first as a growing sapling does. */
final class ModTreeFeatures {
    private ModTreeFeatures() {
    }

    static boolean exists(ServerLevel level, ResourceLocation feature) {
        return level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).get(feature) != null;
    }

    static boolean place(ServerLevel level, WorldGenLevel target, ResourceLocation feature, RandomSource random, BlockPos origin) {
        ConfiguredFeature<?, ?> resolved = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).get(feature);
        if (resolved == null) {
            return false;
        }
        BlockState sapling = target.getBlockState(origin);
        boolean cleared = sapling.is(BlockTags.SAPLINGS);
        if (cleared) {
            target.setBlock(origin, target.getFluidState(origin).createLegacyBlock(), Block.UPDATE_INVISIBLE);
        }
        boolean placed = resolved.place(target, level.getChunkSource().getGenerator(), random, origin);
        if (!placed && cleared) {
            target.setBlock(origin, sapling, Block.UPDATE_INVISIBLE);
        }
        return placed;
    }
}
