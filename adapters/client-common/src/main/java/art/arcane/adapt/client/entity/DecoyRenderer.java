package art.arcane.adapt.client.entity;

import art.arcane.adapt.mod.registry.entity.AdaptDecoy;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.player.RemotePlayer;

/** Draws a decoy as its owner: a stand-in player with the owner's skin, drawn by the vanilla player renderer. */
public final class DecoyRenderer<T extends AdaptEntity> extends EntityRenderer<T, DecoyRenderer.State> {
    private final EntityRenderDispatcher dispatcher;

    public static final class State extends EntityRenderState {
        private EntityRenderState player;
    }

    public DecoyRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.dispatcher = context.getEntityRenderDispatcher();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(T entity, State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.player = null;
        if (entity instanceof AdaptDecoy decoy) {
            RemotePlayer stand = DecoyStandIns.of(decoy);
            if (stand != null) {
                state.player = dispatcher.extractEntity(stand, partialTick);
            }
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.player != null) {
            dispatcher.submit(state.player, camera, 0.0D, 0.0D, 0.0D, pose, collector);
        }
        super.submit(state, pose, collector, camera);
    }
}
