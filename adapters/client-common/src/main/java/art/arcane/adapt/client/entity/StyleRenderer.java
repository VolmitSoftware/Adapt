package art.arcane.adapt.client.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

/**
 * Draws thrown items, thrown blocks, bolts and hooks: a spinning item tumbles end over end edge-on along its flight,
 * other items face the camera, and a shown block turns in place.
 * A bolt with no shown item draws an arrow and a hook a tripwire hook; a homing bolt draws nothing here, its streak
 * is a world line.
 */
public final class StyleRenderer<T extends AdaptEntity> extends EntityRenderer<T, StyleRenderer.State> {
    private final ItemModelResolver items;

    public static final class State extends EntityRenderState {
        private final ItemStackRenderState item = new ItemStackRenderState();
        private final MovingBlockRenderState block = new MovingBlockRenderState();
        private boolean drawsBlock;
        private boolean spins;
        private float spin;
        private float heading;
        private float lift;
    }

    public StyleRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.items = context.getItemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(T entity, State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        BlockState block = entity.shownBlock();
        state.drawsBlock = !block.isAir() && block.getRenderShape() != RenderShape.INVISIBLE;
        state.item.clear();
        boolean turns = entity.kind() != EntityKind.BOLT && entity.kind() != EntityKind.HOOK;
        Tumble.Track track = turns ? Tumble.track(entity, partialTick) : null;
        state.spins = track != null && track.spins();
        state.spin = state.spins ? track.spin() : 0.0F;
        state.heading = state.spins ? track.heading(Tumble.restingHeading(entity)) : 0.0F;
        state.lift = entity.getBbHeight() * 0.5F;
        if (state.drawsBlock && entity.level() instanceof ClientLevel level) {
            BlockPos at = BlockPos.containing(entity.getX(), entity.getBoundingBox().maxY, entity.getZ());
            state.block.randomSeedPos = entity.blockPosition();
            state.block.blockPos = at;
            state.block.blockState = block;
            state.block.biome = level.getBiome(at);
            state.block.cardinalLighting = level.cardinalLighting();
            state.block.lightEngine = level.getLightEngine();
            return;
        }
        ItemStack shown = shown(entity);
        if (!shown.isEmpty()) {
            items.updateForNonLiving(state.item, shown, state.spins ? ItemDisplayContext.NONE : ItemDisplayContext.GROUND, entity);
        }
    }

    private static ItemStack shown(AdaptEntity entity) {
        if (entity.kind() == EntityKind.BOLT && entity.link() >= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack shown = entity.shownItem();
        if (!shown.isEmpty()) {
            return shown;
        }
        if (entity.kind() == EntityKind.BOLT) {
            return new ItemStack(Items.ARROW);
        }
        return entity.kind() == EntityKind.HOOK ? new ItemStack(Items.TRIPWIRE_HOOK) : ItemStack.EMPTY;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.drawsBlock) {
            pose.pushPose();
            pose.translate(0.0D, 0.5D, 0.0D);
            pose.mulPose(new Matrix4f().rotationX((float) Math.toRadians(state.spin)));
            pose.translate(-0.5D, -0.5D, -0.5D);
            collector.submitMovingBlock(pose, state.block, state.outlineColor);
            pose.popPose();
        } else if (!state.item.isEmpty()) {
            pose.pushPose();
            if (state.spins) {
                Tumble.apply(pose, state.heading, state.spin, state.lift);
            } else {
                pose.mulPose(new Matrix4f().rotation(camera.orientation));
            }
            state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }
        super.submit(state, pose, collector, camera);
    }
}
