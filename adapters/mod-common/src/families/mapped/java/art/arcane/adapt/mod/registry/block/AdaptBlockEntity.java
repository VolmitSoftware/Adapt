package art.arcane.adapt.mod.registry.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** The data of a declared block, held as the tag its definition's codec writes. */
public class AdaptBlockEntity extends BlockEntity {
    private static final String DATA_KEY = "adapt_data";

    private Tag data;

    public AdaptBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public Tag data() {
        return data;
    }

    public void data(Tag value) {
        this.data = value;
        setChanged();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        data = tag.contains(DATA_KEY) ? tag.get(DATA_KEY) : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (data != null) {
            tag.put(DATA_KEY, data);
        }
    }
}
