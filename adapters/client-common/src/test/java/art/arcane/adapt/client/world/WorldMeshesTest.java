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
    void shouldLayACardFlatWithItsWidthAcrossTheGivenDirection() {
        Vec3 across = new Vec3(1.0D, 0.0D, 1.0D).normalize();
        WorldMeshes.show("a", WorldMeshes.card(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), new double[]{0.5D, 0.5D},
                new double[]{1.0D, -1.0D}).across(across));

        float[] vertices = WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0).vertices();

        assertEquals(4 * WorldMeshes.STRIDE, vertices.length);
        for (int vertex = 0; vertex < 4; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE];
            double z = vertices[vertex * WorldMeshes.STRIDE + 2];
            assertEquals(0.0D, x * across.z() - z * across.x(), 1.0E-5D);
            assertEquals(0.5D, Math.abs(x * across.x() + z * across.z()), 1.0E-5D);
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

    @Test
    void shouldDrawOnlyTheSweptPartOfADisc() {
        WorldMeshes.show("a", WorldMeshes.disc(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 2.0D).segments(8).sweep(0.0D, Math.PI * 0.5D));

        float[] vertices = WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0).vertices();

        assertEquals(8 * 4 * WorldMeshes.STRIDE, vertices.length);
        for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
            assertTrue(vertices[vertex * WorldMeshes.STRIDE] >= -1.0E-5D, "the quarter turn stays east of the centre");
            assertTrue(vertices[vertex * WorldMeshes.STRIDE + 2] <= 1.0E-5D, "and north of it");
        }
    }

    @Test
    void shouldWindAClimbingBandIntoACoil() {
        WorldMeshes.show("a", WorldMeshes.band(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 0.0D, 0.5D).segments(16).sweep(0.0D, Math.PI * 4.0D)
                .climb(4.0D));

        float[] vertices = WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0).vertices();

        double highest = 0.0D;
        for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE];
            double z = vertices[vertex * WorldMeshes.STRIDE + 2];
            assertEquals(1.0D, Math.sqrt(x * x + z * z), 1.0E-5D);
            highest = Math.max(highest, vertices[vertex * WorldMeshes.STRIDE + 1]);
        }
        assertEquals(4.5D, highest, 1.0E-5D);
    }

    @Test
    void shouldDrawNothingForAnEmptySweep() {
        WorldMeshes.show("a", WorldMeshes.disc(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 2.0D).sweep(0.0D, 0.0D));

        assertTrue(WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).isEmpty());
    }

    @Test
    void shouldPlayASurfaceByItselfForItsTicks() {
        WorldMeshes.play("a", 3, (int age) -> WorldMeshes.sprite(TEXTURE, new Vec3(0.0D, age, 0.0D), 1.0D, 1.0D));

        WorldMeshes.tick();
        WorldMeshes.tick();
        float[] last = WorldMeshes.frame(0.0D, 2.0D, 4.0D, 1.0F).get(0).vertices();
        WorldMeshes.tick();
        WorldMeshes.tick();

        assertEquals(0.5D, Math.max(last[1], last[WorldMeshes.STRIDE * 2 + 1]), 1.0E-5D, "the surface stands at its second age");
        assertTrue(WorldMeshes.frame(0.0D, 0.0D, 4.0D, 1.0F).isEmpty());
    }

    @Test
    void shouldDrawOnlyTheSweptPartOfAnArcAndFadeItsEnds() {
        WorldMeshes.show("a", WorldMeshes.arc(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 2.0D, 0.0D, Math.PI * 0.5D)
                .axis(new Vec3(1.0D, 0.0D, 0.0D)).segments(4).ends(0.0D, 0.5D));

        WorldMeshes.Batch batch = WorldMeshes.frame(0.0D, 0.0D, 10.0D, 1.0F).get(0);
        float[] vertices = batch.vertices();
        int[] colors = batch.colors();

        assertEquals(4 * 4, colors.length);
        for (int vertex = 0; vertex < colors.length; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE];
            double y = vertices[vertex * WorldMeshes.STRIDE + 1];
            double z = vertices[vertex * WorldMeshes.STRIDE + 2] + 10.0D;
            double reach = Math.sqrt(y * y + z * z);
            assertEquals(0.0D, x, 1.0E-5D);
            assertTrue(y >= -1.0E-5D && z <= 1.0E-5D);
            assertTrue(Math.abs(reach - 1.0D) < 1.0E-5D || Math.abs(reach - 2.0D) < 1.0E-5D);
        }
        assertEquals(255, colors[0] >>> 24);
        assertEquals(0.0F, vertices[3], 1.0E-6F);
        assertEquals(0, colors[colors.length - 1] >>> 24);
        assertEquals(1.0F, vertices[(colors.length - 1) * WorldMeshes.STRIDE + 3], 1.0E-6F);
    }
}
