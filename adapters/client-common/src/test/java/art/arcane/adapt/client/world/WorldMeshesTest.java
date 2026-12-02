package art.arcane.adapt.client.world;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldMeshesTest {
    private static final Id TEXTURE = Id.adapt("textures/fx/star.png");

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    @Test
    void shouldDrawOneQuadPerSegmentAndRingOfASphere() {
        WorldMeshes.show("a", WorldMeshes.sphere(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 2.0D, 4, 0.0D, 1.0D).segments(8));

        List<WorldMeshes.Batch> frame = WorldMeshes.frame(0.0D, 0.0D, 10.0D, 1.0F);

        assertEquals(1, frame.size());
        assertEquals(8 * 4 * 4, frame.get(0).colors().length);
        assertEquals(frame.get(0).colors().length * WorldMeshes.STRIDE, frame.get(0).vertices().length);
    }

    @Test
    void shouldPlaceVerticesRelativeToTheCamera() {
        WorldMeshes.show("a", WorldMeshes.disc(TEXTURE, new Vec3(5.0D, 1.0D, 5.0D), 1.0D, 2.0D).segments(4));

        float[] vertices = WorldMeshes.frame(5.0D, 0.0D, 5.0D, 1.0F).get(0).vertices();

        for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE];
            double y = vertices[vertex * WorldMeshes.STRIDE + 1];
            double z = vertices[vertex * WorldMeshes.STRIDE + 2];
            double reach = Math.sqrt(x * x + z * z);
            assertEquals(1.0D, y, 1.0E-5D);
            assertTrue(Math.abs(reach - 1.0D) < 1.0E-5D || Math.abs(reach - 2.0D) < 1.0E-5D);
        }
    }

    @Test
    void shouldEaseFromLastTickToThisOne() {
        WorldMeshes.show("a", WorldMeshes.sprite(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 1.0D).alpha(0.0D));
        WorldMeshes.tick();
        WorldMeshes.show("a", WorldMeshes.sprite(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 1.0D).alpha(1.0D));

        int half = WorldMeshes.frame(0.0D, 0.0D, 4.0D, 0.5F).get(0).colors()[0];
        int full = WorldMeshes.frame(0.0D, 0.0D, 4.0D, 1.0F).get(0).colors()[0];

        assertEquals(128, half >>> 24);
        assertEquals(255, full >>> 24);
    }

    @Test
    void shouldDropAMeshNotShownAgain() {
        WorldMeshes.show("a", WorldMeshes.sprite(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 1.0D));
        WorldMeshes.tick();
        assertEquals(1, WorldMeshes.frame(0.0D, 0.0D, 4.0D, 0.5F).size());

        WorldMeshes.tick();

        assertTrue(WorldMeshes.frame(0.0D, 0.0D, 4.0D, 0.5F).isEmpty());
    }

    @Test
    void shouldSkipAnInvisibleMesh() {
        WorldMeshes.show("a", WorldMeshes.sprite(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 1.0D).alpha(0.0D));

        assertTrue(WorldMeshes.frame(0.0D, 0.0D, 4.0D, 1.0F).isEmpty());
    }
}
