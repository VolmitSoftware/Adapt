package art.arcane.adapt.mod.mixin.fidelity;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Set;

/** The block entity type constructor, private on this version. */
@Mixin(BlockEntityType.class)
public interface BlockEntityTypeInvoker {
    @Invoker("<init>")
    static <T extends BlockEntity> BlockEntityType<T> create(BlockEntityType.BlockEntitySupplier<? extends T> supplier, Set<Block> blocks) {
        throw new AssertionError();
    }
}
