package art.arcane.adapt.client.world;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldMeshesTest {
    private static final Id TEXTURE = Id.adapt("textures/fx/star.png");

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    @Test
    void sameTickReplacementNeverBlendsARibbonWithThePreviousSprite() {
        Vec3[] points = {Vec3.ZERO, new Vec3(1, 1, 0), new Vec3(2, 0, 0)};
        WorldMeshes.show("swing", WorldMeshes.sprite(TEXTURE, Vec3.ZERO, 1, 1));
        WorldMeshes.tick();
        WorldMeshes.show("swing", WorldMeshes.sprite(TEXTURE, Vec3.UP, 1, 1));
        WorldMeshes.show("swing", WorldMeshes.ribbon(TEXTURE, Vec3.ZERO, points, new double[]{.05, .2, .01}));
        for (float partial : new float[]{0, .5F, 1}) {
            var frame = WorldMeshes.frame(0, 1, 5, partial);
            assertEquals(1, frame.size());
            assertEquals(8 * WorldMeshes.STRIDE, frame.getFirst().vertices().length);
        }
        WorldMeshes.tick();
        WorldMeshes.show("swing", WorldMeshes.ribbon(TEXTURE, Vec3.ZERO, points, new double[]{.05, .2, .01}));
        WorldMeshes.show("swing", WorldMeshes.sprite(TEXTURE, Vec3.ZERO, 1, 1));
        assertEquals(4, WorldMeshes.frame(0, 1, 5, .5F).getFirst().colors().length);
    }

    @Test
    void ribbonInterpolatesEveryPointAndSharesEdgesThroughTheBend() {
        for (int i = 0; i < 2; i++) {
            Vec3[] path = {new Vec3(0, i, 0), new Vec3(1, 1 + i, 0), new Vec3(2, i, 0)};
            WorldMeshes.show("trail", WorldMeshes.ribbon(TEXTURE, Vec3.ZERO, path, new double[]{0.3, 0.2, 0}));
            WorldMeshes.tick();
        }
        float[] v = WorldMeshes.frame(0, 1, 6, 0.5F).get(0).vertices();
        int stride = WorldMeshes.STRIDE;
        assertEquals(8 * stride, v.length);
        assertEquals(1.5, (v[stride + 1] + v[2 * stride + 1]) * 0.5, 1E-5);
        for (int i = 0; i < stride; i++) {
            assertEquals(v[stride + i], v[4 * stride + i]);
            assertEquals(v[2 * stride + i], v[7 * stride + i]);
        }
    }

    @Test
    void everyQuadOfARibbonIsWoundTowardTheCamera() {
        Vec3[] straight = {Vec3.ZERO, new Vec3(1, 0.2, 0), new Vec3(2, 0.1, 0.3)};
        // From the last camera the line of sight crosses the path, so the ribbon keeps a side that now lies the other way.
        Vec3[] doubled = {Vec3.ZERO, new Vec3(0, 0.2, 2), new Vec3(0, 0.6, 3), new Vec3(0, 1.4, 3), new Vec3(0, 1.8, 2), new Vec3(0, 2, 0)};
        for (Vec3[] path : List.of(straight, doubled)) {
            double[] widths = new double[path.length];
            Arrays.fill(widths, 0.05D);
            for (Vec3 camera : List.of(new Vec3(0.5, 1, 6), new Vec3(0.3, 1, -6), new Vec3(5, 4, 1), new Vec3(-4, -3, 2))) {
                WorldMeshes.show("ribbon", WorldMeshes.ribbon(TEXTURE, Vec3.ZERO, path, widths));
                WorldMeshes.Batch batch = WorldMeshes.frame(camera.x(), camera.y(), camera.z(), 1).getFirst();
                assertEquals((path.length - 1) * 4, batch.colors().length);
                for (int quad = 0; quad < path.length - 1; quad++) {
                    assertTrue(facing(batch, quad, camera) > 0, "quad " + quad + " from " + camera);
                }
            }
        }
    }

    @Test
    void closedShapesShowTheirFrontOutsideAndFlatOnesOnBothSides() {
        Vec3 beside = new Vec3(6, 0.5, 0);
        Vec3 above = new Vec3(0, 6, 0);
        for (WorldMeshes.Mesh closed : List.of(WorldMeshes.band(TEXTURE, Vec3.ZERO, 2, 0, 1), WorldMeshes.sphere(TEXTURE, Vec3.ZERO, 2),
                WorldMeshes.lathe(TEXTURE, Vec3.ZERO, new double[]{0.1, 2}, new double[]{1, 0}))) {
            assertTrue(nearest(closed, beside) > 0);
            assertTrue(nearest(closed, new Vec3(0, 0.5, 0)) < 0);
        }
        for (WorldMeshes.Mesh flat : List.of(WorldMeshes.disc(TEXTURE, Vec3.ZERO, 1, 2), WorldMeshes.arc(TEXTURE, Vec3.ZERO, 1, 2, 0, 2))) {
            assertTrue(nearest(flat, above) > 0);
            assertTrue(nearest(flat, above.multiply(-1)) > 0);
        }
        Vec3 through = new Vec3(0, 0, 1);
        for (double way : new double[]{2, -2}) {
            WorldMeshes.Mesh standing = WorldMeshes.arc(TEXTURE, Vec3.ZERO, 1, 2, 0, way).axis(through);
            assertTrue(nearest(standing, through.multiply(6)) > 0);
            assertTrue(nearest(standing, through.multiply(-6)) > 0);
        }
        assertTrue(nearest(WorldMeshes.sprite(TEXTURE, Vec3.ZERO, 1, 1), beside) > 0);
    }

    @Test
    void aThickShellIsTheSameFromEverySideCapsIncluded() {
        WorldMeshes.show("brick", WorldMeshes.lathe(TEXTURE, Vec3.ZERO, new double[]{0, 1, 1, 0}, new double[]{0.5, 0.5, -0.5, -0.5}));

        float[] above = WorldMeshes.frame(0, 6, 0, 1).getFirst().vertices();

        assertArrayEquals(above, WorldMeshes.frame(0, -6, 0, 1).getFirst().vertices());
        assertArrayEquals(above, WorldMeshes.frame(6, 0, 0, 1).getFirst().vertices());
    }

    /** How far the quad of {@code mesh} nearest {@code camera} faces it: above zero shows its lit front. */
    private static double nearest(WorldMeshes.Mesh mesh, Vec3 camera) {
        WorldMeshes.clear();
        WorldMeshes.show("shape", mesh);
        WorldMeshes.Batch batch = WorldMeshes.frame(camera.x(), camera.y(), camera.z(), 1).getFirst();
        double distance = Double.MAX_VALUE;
        double facing = 0;
        for (int quad = 0; quad < batch.colors().length / 4; quad++) {
            double reach = corner(batch, quad, 0).add(corner(batch, quad, 2)).multiply(0.5).subtract(camera).length();
            if (reach < distance) {
                distance = reach;
                facing = facing(batch, quad, camera);
            }
        }
        return facing;
    }

    private static double facing(WorldMeshes.Batch batch, int quad, Vec3 camera) {
        Vec3 first = corner(batch, quad, 0);
        Vec3 second = corner(batch, quad, 1);
        return second.subtract(first).cross(corner(batch, quad, 2).subtract(second)).dot(camera.subtract(first));
    }

    private static Vec3 corner(WorldMeshes.Batch batch, int quad, int corner) {
        int at = (quad * 4 + corner) * WorldMeshes.STRIDE;
        float[] v = batch.vertices();
        return new Vec3(batch.originX() + v[at], batch.originY() + v[at + 1], batch.originZ() + v[at + 2]);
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

        float[] vertices = BatchPoints.fromCamera(WorldMeshes.frame(5.0D, 0.0D, 5.0D, 1.0F).get(0), 5.0D, 0.0D, 5.0D);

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

        float[] vertices = BatchPoints.fromCamera(WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0), 0.0D, 0.0D, 0.0D);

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
    void shouldReleaseACopyThatFadesDrawsInAndFollows() {
        WorldMeshes.Mesh disc = WorldMeshes.disc(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 2.0D).segments(4);
        WorldMeshes.show("a", disc.released(0.5D, new Vec3(3.0D, 0.0D, 0.0D)));

        WorldMeshes.Batch batch = WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0);
        float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
        double far = 0.0D;
        for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE] - 3.0D;
            double z = vertices[vertex * WorldMeshes.STRIDE + 2];
            far = Math.max(far, Math.sqrt(x * x + z * z));
        }
        assertEquals(1.8D, far, 1.0E-5D);
        assertEquals(128, batch.colors()[0] >>> 24);
        WorldMeshes.clear();
        WorldMeshes.show("b", disc);
        assertEquals(255, WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0).colors()[0] >>> 24);
    }

    @Test
    void shouldKnowWhatWasShownThisTick() {
        WorldMeshes.show("a", WorldMeshes.sprite(TEXTURE, new Vec3(0.0D, 0.0D, 0.0D), 1.0D, 1.0D));

        assertTrue(WorldMeshes.showing("a"));
        assertTrue(!WorldMeshes.showing("b"));
        WorldMeshes.tick();
        assertTrue(!WorldMeshes.showing("a"));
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

        float[] vertices = BatchPoints.fromCamera(WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0), 0.0D, 0.0D, 0.0D);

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

        float[] vertices = BatchPoints.fromCamera(WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0), 0.0D, 0.0D, 0.0D);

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
        float[] last = BatchPoints.fromCamera(WorldMeshes.frame(0.0D, 2.0D, 4.0D, 1.0F).get(0), 0.0D, 2.0D, 4.0D);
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
        float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 10.0D);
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

    @Test
    void shouldPlaceABatchRoundItsFirstMeshLikeAnEntity() {
        WorldMeshes.show("a", WorldMeshes.disc(TEXTURE, new Vec3(1000.5D, 70.0D, -2000.25D), 1.0D, 2.0D).segments(4));

        WorldMeshes.Batch batch = WorldMeshes.frame(990.0D, 72.0D, -1990.0D, 1.0F).get(0);

        assertEquals(1000.5D, batch.originX());
        assertEquals(70.0D, batch.originY());
        assertEquals(-2000.25D, batch.originZ());
        float[] vertices = batch.vertices();
        for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE];
            double z = vertices[vertex * WorldMeshes.STRIDE + 2];
            double reach = Math.sqrt(x * x + z * z);
            assertEquals(0.0D, vertices[vertex * WorldMeshes.STRIDE + 1], 1.0E-6D);
            assertTrue(Math.abs(reach - 1.0D) < 1.0E-6D || Math.abs(reach - 2.0D) < 1.0E-6D);
        }
    }

    @Test
    void shouldBuildTheSameSurfaceWhereverTheCameraIs() {
        WorldMeshes.show("a", WorldMeshes.sphere(TEXTURE, new Vec3(12.0D, 64.0D, -7.0D), 3.0D));
        WorldMeshes.show("b", WorldMeshes.band(TEXTURE, new Vec3(20.0D, 66.0D, -3.0D), 2.0D, 0.0D, 1.0D));

        WorldMeshes.Batch here = WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).get(0);
        WorldMeshes.Batch there = WorldMeshes.frame(153.7D, 90.2D, -48.9D, 1.0F).get(0);

        assertEquals(here.originX(), there.originX());
        assertEquals(here.originY(), there.originY());
        assertEquals(here.originZ(), there.originZ());
        assertArrayEquals(here.vertices(), there.vertices());
    }

    @Test
    void shouldKeepASecondMeshOfABatchAtItsOwnCentre() {
        WorldMeshes.show("a", WorldMeshes.disc(TEXTURE, new Vec3(4.0D, 60.0D, 4.0D), 0.5D, 1.0D).segments(4));
        WorldMeshes.show("b", WorldMeshes.disc(TEXTURE, new Vec3(-6.0D, 63.0D, 9.0D), 0.5D, 1.0D).segments(4));

        WorldMeshes.Batch batch = WorldMeshes.frame(1.0D, 62.0D, 1.0D, 1.0F).get(0);
        float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);

        int near = 0;
        int far = 0;
        for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE];
            double y = vertices[vertex * WorldMeshes.STRIDE + 1];
            double z = vertices[vertex * WorldMeshes.STRIDE + 2];
            if (Math.abs(y - 60.0D) < 1.0E-5D && Math.hypot(x - 4.0D, z - 4.0D) < 1.0001D) {
                near++;
            } else if (Math.abs(y - 63.0D) < 1.0E-5D && Math.hypot(x + 6.0D, z - 9.0D) < 1.0001D) {
                far++;
            }
        }
        assertEquals(16, near);
        assertEquals(16, far);
    }

    @Test
    void shouldTurnASpriteToTheCameraWithoutMovingItsCentre() {
        Vec3 center = new Vec3(8.0D, 65.0D, 8.0D);
        WorldMeshes.show("a", WorldMeshes.sprite(TEXTURE, center, 1.0D, 1.0D));

        for (double[] camera : new double[][]{{0.0D, 65.0D, 8.0D}, {8.0D, 65.0D, 30.0D}, {-3.0D, 80.0D, -5.0D}}) {
            WorldMeshes.Batch batch = WorldMeshes.frame(camera[0], camera[1], camera[2], 1.0F).get(0);
            float[] vertices = batch.vertices();
            double[] middle = new double[3];
            for (int vertex = 0; vertex < 4; vertex++) {
                for (int axis = 0; axis < 3; axis++) {
                    middle[axis] += vertices[vertex * WorldMeshes.STRIDE + axis] / 4.0D;
                }
            }
            double[] sight = {center.x() - camera[0], center.y() - camera[1], center.z() - camera[2]};
            for (int vertex = 0; vertex < 4; vertex++) {
                double across = 0.0D;
                for (int axis = 0; axis < 3; axis++) {
                    across += (vertices[vertex * WorldMeshes.STRIDE + axis] - middle[axis]) * sight[axis];
                }
                assertEquals(0.0D, across, 1.0E-4D, "the quad lies across the line of sight");
            }
            assertEquals(center.x(), batch.originX() + middle[0], 1.0E-5D);
            assertEquals(center.y(), batch.originY() + middle[1], 1.0E-5D);
            assertEquals(center.z(), batch.originZ() + middle[2], 1.0E-5D);
        }
    }

    @Test
    void antipodalRotationsPreserveTheSolidThroughInterpolationAndExpire() {
        Vec3 size = new Vec3(1, 2, 3);
        for (Quat rotation : List.of(Quat.IDENTITY, new Quat(0, 0, 0, -1))) {
            WorldMeshes.show("lip", WorldMeshes.piece(Vec3.ZERO, FxPiece.SEAM,
                    new Transform(Vec3.ZERO, rotation, size, Quat.IDENTITY)));
            if (rotation == Quat.IDENTITY) {
                WorldMeshes.tick();
            }
        }
        WorldMeshes.Batch half = WorldMeshes.frame(0, 0, 4, 0.5F).get(0);
        assertEquals(FxPiece.SEAM.cuts().size() * 6 * 4, half.colors().length);
        assertArrayEquals(WorldMeshes.frame(0, 0, 4, 1).get(0).vertices(), half.vertices(), 1E-6F);
        WorldMeshes.tick();
        WorldMeshes.tick();
        assertTrue(WorldMeshes.frame(0, 0, 4, 1).isEmpty());
    }

    @Test
    void panelsBreakUpTheRimWithoutAddingQuadsOrCameraDependentNoise() {
        for (SurfaceProfile profile : SurfaceProfile.values()) {
            WorldMeshes.show("edge", WorldMeshes.band(TEXTURE, Vec3.ZERO, 3, 0, 1).segments(18).panels(profile));
            WorldMeshes.Batch band = WorldMeshes.frame(0, 0, 4, 1).get(0);
            assertEquals(18 * 4, band.colors().length);
            assertArrayEquals(band.vertices(), WorldMeshes.frame(5, 1, -3, 1).get(0).vertices());
            assertTrue(profile.gap() > 0 && profile.gap() < 1);
            for (int i = 0; i < 18; i++) {
                assertTrue(profile.height(i) > 0 && profile.height(i) <= 1);
            }
        }
    }
}
