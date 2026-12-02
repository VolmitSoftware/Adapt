package art.arcane.adapt.client.layer;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.api.viewer.LayerLook;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Draws {@link LayerClient} layers on living entities: shells on the entity's own model, carried items at body anchors
 * and count pips over the head. The model keeps its vanilla pose.
 */
public final class LayerRender {
    private static final Identifier SWIRL = Identifier.withDefaultNamespace("textures/entity/creeper/creeper_armor.png");
    private static final String PIP = "●";
    private static final float SHELL_GROWTH = 1.06F;
    private static final float ITEM_SCALE = 0.45F;
    private static final float DECAL = 0.18F;
    private static final float NAMEPLATE_LIFT = 0.8F;
    private static final int NAMEPLATE_BACKGROUND = 0x40000000;

    private LayerRender() {
    }

    /** What one entity draws this frame: its layers and the nameplate only this client sees. */
    public record Draw(List<Entry> entries, Component nameplate) {
        boolean empty() {
            return entries.isEmpty() && nameplate == null;
        }
    }

    record Entry(LayerStyle style, int value, ItemStackRenderState item) {
    }

    /** Reads the entity's layers into its render state; called at the end of extraction. */
    public static void extract(LivingEntity entity, LivingEntityRenderState state) {
        if (!(state instanceof LayerCarrier carrier)) {
            return;
        }
        List<ClientLayer> layers = LayerClient.layers(entity.getId());
        Component nameplate = NameplateClient.text(entity.getId());
        if (layers.isEmpty() && nameplate == null) {
            carrier.adapt$layers(null);
            return;
        }
        ItemModelResolver resolver = Minecraft.getInstance().getItemModelResolver();
        List<Entry> entries = new ArrayList<>(layers.size());
        for (ClientLayer layer : layers) {
            LayerStyle style = LayerStyle.of(layer);
            ItemStackRenderState item = null;
            ItemStack stack = style.carries() ? stack(layer) : ItemStack.EMPTY;
            if (!stack.isEmpty()) {
                item = new ItemStackRenderState();
                resolver.updateForLiving(item, stack, ItemDisplayContext.FIXED, entity);
            }
            entries.add(new Entry(style, layer.value(), item));
        }
        carrier.adapt$layers(new Draw(List.copyOf(entries), nameplate));
    }

    /** Shells, drawn in model space before the renderer pops its pose. */
    public static void submitShells(EntityModel<?> model, LivingEntityRenderState state, PoseStack pose,
                                    SubmitNodeCollector collector) {
        Draw draw = draw(state);
        if (draw == null || state.isInvisible) {
            return;
        }
        for (Entry entry : draw.entries()) {
            LayerStyle look = entry.style();
            if (look.shell() == LayerStyle.Shell.NONE) {
                continue;
            }
            RenderType type = look.shell() == LayerStyle.Shell.SWIRL
                    ? RenderTypes.energySwirl(SWIRL, (state.ageInTicks * 0.01F) % 1.0F, (state.ageInTicks * 0.01F) % 1.0F)
                    : RenderTypes.entityTranslucent(Identifier.parse(look.texture()));
            int color = look.shell() == LayerStyle.Shell.SWIRL ? dim(look.color()) : look.color();
            float centre = 1.501F - (state.boundingBoxHeight / Math.max(0.01F, state.scale)) * 0.5F;
            pose.pushPose();
            pose.translate(0.0F, centre, 0.0F);
            pose.scale(SHELL_GROWTH, SHELL_GROWTH, SHELL_GROWTH);
            pose.translate(0.0F, -centre, 0.0F);
            ModelSubmit.submit(model, state, pose, collector, type, color);
            pose.popPose();
        }
    }

    /** Carried items and pips, drawn at the entity's feet after the model. */
    public static void submitAttached(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                      CameraRenderState camera) {
        Draw draw = draw(state);
        if (draw == null || state.isInvisible) {
            return;
        }
        float height = state.boundingBoxHeight;
        float half = state.boundingBoxWidth * 0.5F;
        int pipRow = 0;
        for (Entry entry : draw.entries()) {
            if (entry.item() != null && !entry.item().isEmpty()) {
                pose.pushPose();
                pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(180.0F - state.bodyRot)));
                anchor(pose, entry.style().anchor(), height, half, state.eyeHeight, state.ageInTicks);
                pose.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
                entry.item().submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
                pose.popPose();
            }
            if (entry.style().decal() != null) {
                pose.pushPose();
                pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(180.0F - state.bodyRot)));
                anchor(pose, entry.style().anchor(), height, half, state.eyeHeight, state.ageInTicks);
                int light = state.lightCoords;
                collector.submitCustomGeometry(pose,
                        RenderTypes.entityTranslucent(Identifier.parse(entry.style().decal())),
                        (PoseStack.Pose at, VertexConsumer consumer) -> decal(at, consumer, light));
                pose.popPose();
            }
            int pips = entry.style().pipCount(entry.value());
            if (pips > 0) {
                pips(pose, collector, camera, state, height + 0.35F + pipRow * 0.18F, pips, entry.style().color());
                pipRow++;
            }
        }
        if (draw.nameplate() != null) {
            nameplate(pose, collector, camera, state, height + NAMEPLATE_LIFT + pipRow * 0.18F, draw.nameplate());
        }
    }

    private static void anchor(PoseStack pose, LayerLook.Anchor anchor, float height, float half, float eye,
                               float age) {
        switch (anchor) {
            case HEAD -> pose.translate(0.0F, height + 0.12F, 0.0F);
            case MOUTH -> pose.translate(0.0F, eye - 0.12F, -(half + 0.12F));
            case BACK -> {
                pose.translate(0.0F, height * 0.62F, half + 0.06F);
                pose.mulPose(new Matrix4f().rotationY((float) Math.PI));
            }
            case CHEST -> pose.translate(0.0F, height * 0.5F, -(half + 0.22F));
            case BODY -> pose.translate(0.0F, height * 0.55F, -(half + 0.02F));
            case FEET -> pose.translate(0.0F, 0.08F, -(half * 0.4F));
            case OFF_HAND -> pose.translate(-(half + 0.08F), height * 0.42F, -0.12F);
            case ABOVE -> {
                pose.translate(0.0F, height + 0.45F + (float) Math.sin(age * 0.1F) * 0.05F, 0.0F);
                pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(age * 3.0F)));
            }
            default -> pose.translate(half + 0.08F, height * 0.42F, -0.12F);
        }
    }

    private static void decal(PoseStack.Pose at, VertexConsumer consumer, int light) {
        float[][] corners = {{-DECAL, -DECAL, 1.0F, 1.0F}, {DECAL, -DECAL, 0.0F, 1.0F}, {DECAL, DECAL, 0.0F, 0.0F},
                {-DECAL, DECAL, 1.0F, 0.0F}};
        for (int pass = 0; pass < 2; pass++) {
            for (int corner = 0; corner < 4; corner++) {
                float[] c = corners[pass == 0 ? corner : 3 - corner];
                consumer.addVertex(at, c[0], c[1], 0.0F).setColor(0xFFFFFFFF).setUv(c[2], c[3])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(at, 0.0F, 0.0F, pass == 0 ? -1.0F : 1.0F);
            }
        }
    }

    private static void pips(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                             LivingEntityRenderState state, float y, int count, int color) {
        Font font = Minecraft.getInstance().font;
        String text = PIP.repeat(count);
        pose.pushPose();
        pose.translate(0.0F, y, 0.0F);
        pose.mulPose(new Matrix4f().rotation(camera.orientation));
        pose.scale(0.025F, -0.025F, 0.025F);
        collector.submitText(pose, -font.width(text) / 2.0F, 0.0F, Component.literal(text).getVisualOrderText(), false,
                Font.DisplayMode.NORMAL, state.lightCoords, 0xFF000000 | color, 0, 0);
        pose.popPose();
    }

    private static void nameplate(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                                  LivingEntityRenderState state, float y, Component text) {
        Font font = Minecraft.getInstance().font;
        pose.pushPose();
        pose.translate(0.0F, y, 0.0F);
        pose.mulPose(new Matrix4f().rotation(camera.orientation));
        pose.scale(0.025F, -0.025F, 0.025F);
        collector.submitText(pose, -font.width(text) / 2.0F, 0.0F, text.getVisualOrderText(), false,
                Font.DisplayMode.NORMAL, state.lightCoords, 0xFFFFFFFF, NAMEPLATE_BACKGROUND, 0);
        pose.popPose();
    }

    private static Draw draw(LivingEntityRenderState state) {
        if (!(state instanceof LayerCarrier carrier)) {
            return null;
        }
        Draw draw = carrier.adapt$layers();
        return draw == null || draw.empty() ? null : draw;
    }

    private static ItemStack stack(ClientLayer layer) {
        if (layer.item() == null) {
            return ItemStack.EMPTY;
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ModConversions.identifier(layer.item()));
        return item.map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static int dim(int color) {
        int alpha = (color >>> 24) & 0xFF;
        int red = ((color >> 16) & 0xFF) * alpha / 255 / 2;
        int green = ((color >> 8) & 0xFF) * alpha / 255 / 2;
        int blue = (color & 0xFF) * alpha / 255 / 2;
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }
}
