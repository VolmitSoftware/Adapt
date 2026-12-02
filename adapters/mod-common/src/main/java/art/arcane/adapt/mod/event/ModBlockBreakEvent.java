package art.arcane.adapt.mod.event;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Block break carrying the experience rolled ahead of vanilla for ores, 0 for blocks whose experience is not known
 * before vanilla drops it. A non-zero experience, or any a handler sets, replaces whatever vanilla would have dropped.
 */
final class ModBlockBreakEvent extends BlockBreakEvent {
    private boolean experienceSet;

    ModBlockBreakEvent(PlayerRef player, BlockRef block) {
        this(player, block, 0);
    }

    ModBlockBreakEvent(PlayerRef player, BlockRef block, int experience) {
        super(player, block, true, experience);
        experienceSet = experience > 0;
    }

    @Override
    public void setExperience(int experience) {
        super.setExperience(experience);
        experienceSet = true;
    }

    boolean experienceSet() {
        return experienceSet;
    }
}
