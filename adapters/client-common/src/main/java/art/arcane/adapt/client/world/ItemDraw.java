package art.arcane.adapt.client.world;

import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Draws flown item models as an item display entity draws its item: the model's turn, a half turn about the vertical,
 * then the item's fixed display transform, lit by the block it is in.
 */
public final class ItemDraw {
    private static final Map<Id, ItemStack> STACKS = new ConcurrentHashMap<>();

    private ItemDraw() {
    }

    public static void items(WorldLayers.Frame frame, List<ItemFlight.Model> models) {
        SubmitNodeCollector collector = WorldSubmit.collector();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (collector == null || level == null || models.isEmpty()) {
            return;
        }
        ItemModelResolver resolver = minecraft.getItemModelResolver();
        PoseStack pose = frame.poseStack();
        for (ItemFlight.Model model : models) {
            ItemStack stack = stack(model.item());
            if (stack.isEmpty()) {
                continue;
            }
            ItemStackRenderState state = new ItemStackRenderState();
            resolver.updateForTopItem(state, stack, ItemDisplayContext.FIXED, level, null, 0);
            Quat turn = model.rotation();
            float scale = (float) model.scale();
            pose.pushPose();
            pose.translate(model.position().x() - frame.cameraX(), model.position().y() - frame.cameraY(),
                    model.position().z() - frame.cameraZ());
            pose.mulPose(new Matrix4f().rotation(new Quaternionf(turn.x(), turn.y(), turn.z(), turn.w()))
                    .rotateY((float) Math.PI).scale(scale));
            state.submit(pose, collector, light(level, model), OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }

    private static int light(ClientLevel level, ItemFlight.Model model) {
        BlockPos at = BlockPos.containing(model.position().x(), model.position().y(), model.position().z());
        return (level.getBrightness(LightLayer.SKY, at) << 20) | (level.getBrightness(LightLayer.BLOCK, at) << 4);
    }

    private static ItemStack stack(Id item) {
        return STACKS.computeIfAbsent(item, (Id id) -> BuiltInRegistries.ITEM.getOptional(ModConversions.identifier(id))
                .map(ItemStack::new).orElse(ItemStack.EMPTY));
    }
}
