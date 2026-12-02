package art.arcane.adapt.mod.registry.block;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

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
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        data = input.read(DATA_KEY, ExtraCodecs.NBT).orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (data != null) {
            output.store(DATA_KEY, ExtraCodecs.NBT, data);
        }
    }
}
