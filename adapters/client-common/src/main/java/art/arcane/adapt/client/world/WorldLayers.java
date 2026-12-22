package art.arcane.adapt.client.world;

import art.arcane.adapt.client.marks.ClientMark;
import art.arcane.adapt.client.marks.MarkClient;
import art.arcane.adapt.client.wave.WaveClient;
import com.mojang.blaze3d.vertex.PoseStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The world-render hook other client systems draw through: lines, ribbons, meshes, ghost blocks. Each loader calls
 * {@link #render} once per frame with the pose stack the level places its entities on and the camera it places them
 * from, so what is drawn here goes through the same transforms as an entity.
 */
public final class WorldLayers {
    private static final Logger LOGGER = LoggerFactory.getLogger("Adapt");
    private static final List<Layer> LAYERS = new CopyOnWriteArrayList<>();
    private static volatile boolean hooked;

    /** One frame of the world pass: the pose stack entities are placed on and the world position of the frame's camera. */
    public record Frame(PoseStack poseStack, double cameraX, double cameraY, double cameraZ, float partialTick) {
    }

    /** Something drawn in the world every frame. */
    public interface Layer {
        void render(Frame frame);
    }

    private WorldLayers() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
    }

    public static void add(Layer layer) {
        LAYERS.add(Objects.requireNonNull(layer, "layer"));
    }

    public static void remove(Layer layer) {
        LAYERS.remove(layer);
    }

    /** True once a loader hooked the world pass on this version; layers never run otherwise. */
    public static boolean hooked() {
        return hooked;
    }

    /** Called by a loader that hooked the world pass. */
    public static void hook() {
        hooked = true;
    }

    /** Draws marks, work areas, entity outlines, bolt trails and shockwave rings, then every layer; a failing layer is removed so it cannot break the frame again. */
    public static void render(Frame frame) {
        try {
            List<ClientMark> marks = MarkClient.visible();
            List<double[]> lines = new ArrayList<>(WorldLines.of(marks, WaveClient.rings()));
            EntityLines.add(lines, frame.partialTick(), new art.arcane.adapt.platform.value.Vec3(frame.cameraX(), frame.cameraY(), frame.cameraZ()));
            AimArc.add(lines, frame.partialTick());
            List<WorldMeshes.Batch> batches = new ArrayList<>(WorldMeshes.frame(frame.cameraX(), frame.cameraY(), frame.cameraZ(),
                    frame.partialTick()));
            AreaVolumes.frame(batches, lines, frame.cameraX(), frame.cameraY(), frame.cameraZ(), frame.partialTick());
            WorldMeshes.Batch ribbons = lines.isEmpty() ? null
                    : LineRibbons.build(lines, frame.cameraX(), frame.cameraY(), frame.cameraZ(), WorldDraw.view());
            if (ribbons != null) {
                batches.add(ribbons);
            }
            WorldDraw.meshes(frame, batches);
        } catch (RuntimeException failure) {
            LOGGER.error("Adapt could not draw marks", failure);
        }
        for (Layer layer : LAYERS) {
            try {
                layer.render(frame);
            } catch (RuntimeException failure) {
                LAYERS.remove(layer);
                LOGGER.error("Adapt world layer {} failed and was removed", layer.getClass().getName(), failure);
            }
        }
    }
}
