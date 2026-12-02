package art.arcane.adapt.mod.event;

import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.mixin.DropExperienceBlockAccess;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The experience a player break of an ore drops, rolled the way vanilla rolls it, so the break event can carry it
 * before vanilla gets to its own roll. 0 when the break drops nothing or the block's experience comes from elsewhere.
 */
final class BlockExperience {
    private static final Id SILK_TOUCH = Id.minecraft("silk_touch");

    private BlockExperience() {
    }

    static int roll(ServerPlayer player, ServerLevel level, BlockState state) {
        if (HookCompat.preventsBlockDrops(player) || !player.hasCorrectToolForDrops(state)) {
            return 0;
        }
        ItemStack tool = player.getMainHandItem();
        if (!tool.isEmpty() && ModRefs.item(tool).enchantmentLevel(SILK_TOUCH) > 0) {
            return 0;
        }
        if (state.getBlock() instanceof DropExperienceBlock ore) {
            return Math.max(0, ((DropExperienceBlockAccess) ore).adapt$xpRange().sample(level.getRandom()));
        }
        if (state.getBlock() instanceof RedStoneOreBlock) {
            return 1 + level.getRandom().nextInt(5);
        }
        return 0;
    }
}
