package art.arcane.adapt.client.layer;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;

/**
 * Draws {@link LayerClient} layers on living entities: shells on the entity's own model, carried items at body anchors,
 * inset cards flush on body faces and one row of count pips over the head. The model keeps its vanilla pose.
 */
public final class LayerRender {
    private static final String PIP = "•";
    private static final float SHELL_GROWTH = 1.06F;
    private static final float ARM_GROWTH = 1.03F;
    private static final float ITEM_SCALE = 0.45F;
    private static final float PIP_ROW = 0.18F;
    private static final float NAMEPLATE_LIFT = 0.8F;
    private static final int NAMEPLATE_BACKGROUND = 0x40000000;

    private LayerRender() {
    }

    /** What one entity draws this frame: its layers, its one pip row and the nameplate only this client sees. */
    public record Draw(List<Entry> entries, List<LayerStyle.PipRun> pips, Component nameplate) {
        boolean empty() {
            return entries.isEmpty() && nameplate == null;
        }
    }

    record Entry(LayerStyle style, ItemStackRenderState item, int insetDepth) {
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
        EnumMap<LayerLook.Anchor, Integer> insets = new EnumMap<>(LayerLook.Anchor.class);
        for (ClientLayer layer : layers) {
            LayerStyle style = LayerStyle.of(layer);
            ItemStackRenderState item = null;
            ItemStack stack = stack(style.item());
            if (!stack.isEmpty()) {
                item = new ItemStackRenderState();
                resolver.updateForLiving(item, stack, ItemDisplayContext.FIXED, entity);
            }
            int depth = 0;
            if (style.decal() != null) {
                depth = insets.getOrDefault(style.anchor(), 0);
                insets.put(style.anchor(), depth + 1);
            }
            entries.add(new Entry(style, item, depth));
        }
        carrier.adapt$layers(new Draw(List.copyOf(entries), LayerStyle.pipRow(layers), nameplate));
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
            boolean leftHanded = state instanceof HumanoidRenderState humanoid && humanoid.mainArm == HumanoidArm.LEFT;
            RenderType type = RenderTypes.entityTranslucent(Identifier.parse(look.texture(leftHanded)));
            float centre = 1.501F - (state.boundingBoxHeight / Math.max(0.01F, state.scale)) * 0.5F;
            pose.pushPose();
            pose.translate(0.0F, centre, 0.0F);
            pose.scale(SHELL_GROWTH, SHELL_GROWTH, SHELL_GROWTH);
            pose.translate(0.0F, -centre, 0.0F);
            ModelSubmit.submit(model, state, pose, collector, type, look.color());
            pose.popPose();
        }
    }

    /**
     * The local player's skin layers on the first-person {@code arm} vanilla just drew: the same part again, a little
     * larger, in each layer's texture for that arm.
     */
    public static void submitArm(ModelPart arm, boolean rightArm, PoseStack pose, SubmitNodeCollector collector, int light) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isInvisible()) {
            return;
        }
        for (LayerStyle.ArmSkin skin : LayerStyle.armSkins(LayerClient.layers(player.getId()), rightArm)) {
            pose.pushPose();
            pose.scale(ARM_GROWTH, ARM_GROWTH, ARM_GROWTH);
            ModelSubmit.submitPart(arm, pose, collector, RenderTypes.entityTranslucent(Identifier.parse(skin.texture())), light,
                    skin.color());
            pose.popPose();
        }
    }

    /** Carried items, insets and the pip row, drawn at the entity's feet after the model. */
    public static void submitAttached(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                      CameraRenderState camera) {
        Draw draw = draw(state);
        if (draw == null || state.isInvisible) {
            return;
        }
        float height = state.boundingBoxHeight;
        float half = state.boundingBoxWidth * 0.5F;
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
                InsetPlacement at = InsetPlacement.of(entry.style().anchor(), height, half, entry.insetDepth());
                pose.pushPose();
                pose.mulPose(new Matrix4f().rotationY((float) Math.toRadians(180.0F - state.bodyRot)));
                pose.translate(0.0F, at.y(), at.z());
                if (at.back()) {
                    pose.mulPose(new Matrix4f().rotationY((float) Math.PI));
                }
                int light = state.lightCoords;
                int color = entry.style().color();
                collector.submitCustomGeometry(pose,
                        RenderTypes.entityTranslucent(Identifier.parse(entry.style().decal())),
                        (PoseStack.Pose quad, VertexConsumer consumer) -> decal(quad, consumer, light, at.halfSize(), color));
                pose.popPose();
            }
        }
        if (!draw.pips().isEmpty()) {
            pips(pose, collector, camera, state, height + 0.35F, draw.pips());
        }
        if (draw.nameplate() != null) {
            nameplate(pose, collector, camera, state, height + NAMEPLATE_LIFT + (draw.pips().isEmpty() ? 0.0F : PIP_ROW),
                    draw.nameplate());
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

    private static void decal(PoseStack.Pose at, VertexConsumer consumer, int light, float half, int color) {
        float[][] corners = {{-half, -half, 1.0F, 1.0F}, {half, -half, 0.0F, 1.0F}, {half, half, 0.0F, 0.0F},
                {-half, half, 1.0F, 0.0F}};
        for (int pass = 0; pass < 2; pass++) {
            for (int corner = 0; corner < 4; corner++) {
                float[] c = corners[pass == 0 ? corner : 3 - corner];
                consumer.addVertex(at, c[0], c[1], 0.0F).setColor(color).setUv(c[2], c[3])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(at, 0.0F, 0.0F, pass == 0 ? -1.0F : 1.0F);
            }
        }
    }

    private static void pips(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera,
                             LivingEntityRenderState state, float y, List<LayerStyle.PipRun> runs) {
        Font font = Minecraft.getInstance().font;
        MutableComponent row = Component.empty();
        for (LayerStyle.PipRun run : runs) {
            row.append(Component.literal(PIP.repeat(run.count()))
                    .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(run.color() & 0xFFFFFF))));
        }
        pose.pushPose();
        pose.translate(0.0F, y, 0.0F);
        pose.mulPose(new Matrix4f().rotation(camera.orientation));
        pose.scale(0.025F, -0.025F, 0.025F);
        collector.submitText(pose, -font.width(row) / 2.0F, 0.0F, row.getVisualOrderText(), false,
                Font.DisplayMode.NORMAL, state.lightCoords, 0xFFFFFFFF, 0, 0);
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

    private static ItemStack stack(Id id) {
        if (id == null) {
            return ItemStack.EMPTY;
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ModConversions.identifier(id));
        return item.map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
}
