package art.arcane.adapt.mod.platform.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AzaleaBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

/** Places a registered tree feature by id, clearing a sapling at the origin first as a growing sapling does. */
final class ModTreeFeatures {
    private ModTreeFeatures() {
    }

    static boolean exists(ServerLevel level, Identifier feature) {
        return level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).getValue(feature) != null;
    }

    static boolean place(ServerLevel level, WorldGenLevel target, Identifier feature, RandomSource random, BlockPos origin) {
        ConfiguredFeature<?, ?> resolved = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).getValue(feature);
        if (resolved == null) {
            return false;
        }
        BlockState sapling = target.getBlockState(origin);
        boolean cleared = sapling.getBlock() instanceof SaplingBlock || sapling.getBlock() instanceof AzaleaBlock;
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
