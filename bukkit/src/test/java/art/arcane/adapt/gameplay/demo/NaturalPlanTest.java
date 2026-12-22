package art.arcane.adapt.gameplay.demo;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NaturalPlanTest {
    private static final DemoSite.Rect CORE = new DemoSite.Rect(-10, -30, 10, 8);

    @Test
    void outlineKeepsTheCoreAndIsNotARect() {
        for (long seed = 0; seed < 20; seed++) {
            SiteShaping.Mask outline = NaturalPlan.outline(CORE, 7, seed);
            for (SiteShaping.Point point : SiteShaping.Mask.of(CORE).points()) {
                assertThat(outline.contains(point.x(), point.z())).isTrue();
            }
            Set<Integer> reachWest = new HashSet<>();
            for (int z = CORE.z1(); z <= CORE.z2(); z++) {
                int x = CORE.x1();
                while (outline.contains(x - 1, z)) {
                    x--;
                }
                reachWest.add(CORE.x1() - x);
            }
            assertThat(reachWest).as("seed %d", seed).hasSizeGreaterThan(1);
            assertThat(outline.contains(CORE.x1() - 8, 0)).isFalse();
        }
    }

    @Test
    void blendIsZeroOnTheCoreAndOneBeyondTheReach() {
        assertThat(NaturalPlan.blend(CORE, 0, 0, 7, 3L)).isZero();
        assertThat(NaturalPlan.blend(CORE, CORE.x2() + 8, 0, 7, 3L)).isEqualTo(1.0);
        assertThat(NaturalPlan.blend(CORE, CORE.x2() + 1, 0, 0, 3L)).isEqualTo(1.0);
    }

    @Test
    void padHeightEasesFromTheCoreToTheGround() {
        assertThat(NaturalPlan.padHeight(6, -1, 0.0, 1)).isEqualTo(-1);
        assertThat(NaturalPlan.padHeight(6, -1, 1.0, 1)).isEqualTo(6);
        int previous = -1;
        for (int step = 0; step <= 10; step++) {
            int height = NaturalPlan.padHeight(6, -1, step / 10.0, 0);
            assertThat(height).isGreaterThanOrEqualTo(previous);
            previous = height;
        }
    }

    @Test
    void reliefStaysOffTheCoreAndWithinABlock() {
        Set<Integer> seen = new HashSet<>();
        for (int x = -30; x <= 30; x++) {
            for (int z = -50; z <= 30; z++) {
                int relief = NaturalPlan.relief(9L, CORE, x, z, 1.0);
                if (CORE.contains(x, z)) {
                    assertThat(relief).isZero();
                }
                assertThat(relief).isBetween(-1, 1);
                seen.add(relief);
                assertThat(NaturalPlan.relief(9L, CORE, x, z, 0.0)).isZero();
            }
        }
        assertThat(seen).contains(-1, 0, 1);
    }

    @Test
    void wornShareFollowsTheAmount() {
        int light = 0;
        int heavy = 0;
        int few = 0;
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                assertThat(NaturalPlan.worn(5L, x, z, 0.0)).isZero();
                int worn = NaturalPlan.worn(5L, x, z, 0.6);
                light += worn == 1 ? 1 : 0;
                heavy += worn == 2 ? 1 : 0;
                few += NaturalPlan.worn(5L, x, z, 0.1) > 0 ? 1 : 0;
            }
        }
        assertThat(light).isPositive();
        assertThat(heavy).isPositive();
        assertThat(few).isLessThan(light + heavy);
    }

    @Test
    void meanderTouchesEveryWaypointAndStaysConnected() {
        List<SiteShaping.Point> waypoints = List.of(new SiteShaping.Point(0, 0), new SiteShaping.Point(20, -10), new SiteShaping.Point(40, 5));
        List<SiteShaping.Point> spine = NaturalPlan.meander(waypoints, 3.0, 8.0, 11L);
        assertThat(spine).contains(waypoints.toArray(new SiteShaping.Point[0]));
        for (int index = 1; index < spine.size(); index++) {
            SiteShaping.Point a = spine.get(index - 1);
            SiteShaping.Point b = spine.get(index);
            assertThat(Math.max(Math.abs(a.x() - b.x()), Math.abs(a.z() - b.z()))).isEqualTo(1);
        }
        boolean bends = false;
        for (SiteShaping.Point point : spine) {
            if (point.x() > 0 && point.x() < 20) {
                double straight = -point.x() / 2.0;
                bends |= Math.abs(point.z() - straight) >= 1.5;
            }
        }
        assertThat(bends).isTrue();
    }

    @Test
    void pathWearFadesAcrossAndAtTheEnds() {
        assertThat(NaturalPlan.pathWear(0, 1.5, 20, 40, 6)).isEqualTo(1.0);
        assertThat(NaturalPlan.pathWear(0, 1.5, 0, 40, 6)).isZero();
        assertThat(NaturalPlan.pathWear(0, 1.5, 3, 40, 6)).isEqualTo(0.5);
        assertThat(NaturalPlan.pathWear(3.0, 1.5, 20, 40, 6)).isZero();
        assertThat(NaturalPlan.pathWear(1.4, 1.5, 20, 40, 6)).isBetween(0.0, 1.0);
    }

    @Test
    void trampleWearIsHeaviestAtTheSpotAndFadesOut() {
        assertThat(NaturalPlan.trampleWear(0, 3.0)).isEqualTo(1.0);
        assertThat(NaturalPlan.trampleWear(1.0, 3.0)).isGreaterThanOrEqualTo(0.6);
        assertThat(NaturalPlan.trampleWear(2.0, 3.0)).isBetween(0.0, 0.6);
        assertThat(NaturalPlan.trampleWear(3.0, 3.0)).isZero();
        assertThat(NaturalPlan.trampleWear(5.0, 3.0)).isZero();
        assertThat(NaturalPlan.trampleWear(0.5, 0.0)).isZero();
        double previous = 1.0;
        for (double distance = 0; distance <= 3.0; distance += 0.25) {
            double wear = NaturalPlan.trampleWear(distance, 3.0);
            assertThat(wear).isLessThanOrEqualTo(previous);
            previous = wear;
        }
    }

    @Test
    void aStartLampStandsOnTheFarSideFromTheCameraBands() {
        List<DemoSite.Rect> bands = List.of(new DemoSite.Rect(12, -30, 20, -4));
        SiteShaping.Point lamp = NaturalPlan.lampSpot(30, -12, bands, 4.0, 2.0);
        double toBandX = 16.5 - 30;
        double toBandZ = -16.5 + 12;
        assertThat((lamp.x() - 30) * toBandX + (lamp.z() + 12) * toBandZ).isLessThan(0.0);
        assertThat(Math.hypot(lamp.x() - 30, lamp.z() + 12)).isBetween(3.0, 6.0);
        SiteShaping.Point behind = NaturalPlan.lampSpot(0, 0, List.of(), 4.0, 0.0);
        assertThat(behind).isEqualTo(new SiteShaping.Point(0, 4));
        assertThat(NaturalPlan.lampSpot(30, -12, bands, 4.0, 2.0)).isEqualTo(lamp);
    }

    @Test
    void driftClumpsWithoutHeightAndRepeats() {
        SiteShaping.Mask area = SiteShaping.Mask.of(new DemoSite.Rect(-40, -40, 40, 40));
        List<SiteShaping.Point> first = NaturalPlan.drift(area, 0.3, 6.0, 4L);
        assertThat(NaturalPlan.drift(area, 0.3, 6.0, 4L)).isEqualTo(first);
        assertThat(first.size()).isBetween(81 * 81 / 10, 81 * 81 / 2);
        int[] quadrants = new int[16];
        for (SiteShaping.Point point : first) {
            quadrants[((point.x() + 40) / 21) * 4 + (point.z() + 40) / 21]++;
        }
        int min = Integer.MAX_VALUE;
        int max = 0;
        for (int count : quadrants) {
            min = Math.min(min, count);
            max = Math.max(max, count);
        }
        assertThat(max).isGreaterThan(min * 3 / 2);
        assertThat(NaturalPlan.drift(area, 0.0, 6.0, 4L)).isEmpty();
    }

    @Test
    void grovesKeepSpacing() {
        SiteShaping.Mask area = SiteShaping.Mask.of(new DemoSite.Rect(-30, -30, 30, 30));
        List<SiteShaping.Point> trees = NaturalPlan.groves(area, 20, 5.0, 2L);
        assertThat(trees).isNotEmpty();
        for (SiteShaping.Point a : trees) {
            for (SiteShaping.Point b : trees) {
                if (a != b) {
                    assertThat(Math.hypot(a.x() - b.x(), a.z() - b.z())).isGreaterThanOrEqualTo(5.0);
                }
            }
        }
    }

    @Test
    void rockFaceJittersLedgesAndLeansOut() {
        NaturalPlan.Face face = new NaturalPlan.Face(-10, 10, 0, 15, -8, 1, 0.3, 2, 21L);
        Set<Integer> depths = new HashSet<>();
        int leaning = 0;
        for (int x = face.x1(); x <= face.x2(); x++) {
            for (int y = face.y1(); y <= face.y2(); y++) {
                int z = NaturalPlan.faceZ(face, x, y);
                depths.add(z);
                assertThat(z).isBetween(face.faceZ() - 1, face.faceZ() + 1 + 2 + face.overhang() + 1);
            }
            leaning += NaturalPlan.faceZ(face, x, face.y2()) > face.faceZ() + 1 ? 1 : 0;
        }
        assertThat(depths.size()).isGreaterThanOrEqualTo(3);
        assertThat(leaning).isPositive();
    }

    @Test
    void strataBandAndSeamFollowsThem() {
        Set<Integer> bands = new HashSet<>();
        int seam = 0;
        for (int x = -20; x <= 20; x++) {
            for (int y = 0; y <= 20; y++) {
                int band = NaturalPlan.stratum(3L, x, y, 3, 2.5);
                assertThat(band).isBetween(0, 2);
                bands.add(band);
                if (NaturalPlan.seam(3L, x, y, 8.0, 1.6)) {
                    seam++;
                    assertThat(Math.abs(y - 8)).isLessThanOrEqualTo(8);
                }
            }
        }
        assertThat(bands).containsExactlyInAnyOrder(0, 1, 2);
        assertThat(seam).isBetween(5, 41 * 4);
    }

    @Test
    void talusHeapsAtTheFoot() {
        for (int x = -20; x <= 20; x++) {
            assertThat(NaturalPlan.talus(1L, x, 0)).isZero();
            assertThat(NaturalPlan.talus(1L, x, 5)).isZero();
            assertThat(NaturalPlan.talus(1L, x, 1)).isGreaterThanOrEqualTo(NaturalPlan.talus(1L, x, 4));
        }
    }

    @Test
    void sitesNeverShareABuildingOrACluster() {
        DemoSite.Rect lot = new DemoSite.Rect(0, 0, 11, 9);
        Set<String> buildings = new HashSet<>();
        Set<NaturalPlan.Cluster> clusters = new HashSet<>();
        for (int site = 0; site < 21; site++) {
            for (int number = 0; number < NaturalPlan.PER_SITE; number++) {
                NaturalPlan.Building building = NaturalPlan.building(NaturalPlan.ordinal(site, number), lot, 77L);
                assertThat(buildings.add(building.wood() + "/" + building.roof())).as("site %d building %d", site, number).isTrue();
                assertThat(clusters.add(NaturalPlan.cluster(NaturalPlan.ordinal(site, number)))).isTrue();
                assertThat(building.footprint().width()).isBetween(5, lot.width());
                assertThat(building.footprint().depth()).isBetween(5, lot.depth());
                assertThat(lot.contains(building.footprint().x1(), building.footprint().z1())).isTrue();
                assertThat(lot.contains(building.footprint().x2(), building.footprint().z2())).isTrue();
            }
        }
        Set<String> all = new HashSet<>();
        for (int ordinal = 0; ordinal < NaturalPlan.BUILDINGS; ordinal++) {
            NaturalPlan.Building building = NaturalPlan.building(ordinal, lot, 1L);
            all.add(building.wood() + "/" + building.roof());
        }
        assertThat(all).hasSize(NaturalPlan.BUILDINGS);
    }
}
