package art.arcane.adapt.gameplay.demo;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SiteShapingTest {
    private static final DemoSite.Rect BED = new DemoSite.Rect(-3, -8, 3, -2);

    @Test
    void irregularKeepsTheShrunkRectAndStaysInsideTheRect() {
        for (long seed = 0; seed < 50; seed++) {
            SiteShaping.Mask mask = SiteShaping.irregular(BED, 2, 3, seed);
            for (int x = BED.x1() + 2; x <= BED.x2() - 2; x++) {
                for (int z = BED.z1() + 2; z <= BED.z2() - 2; z++) {
                    assertThat(mask.contains(x, z)).as("seed %d cell %d %d", seed, x, z).isTrue();
                }
            }
            assertThat(mask.contains(BED.x1() - 1, BED.z1())).isFalse();
            assertThat(mask.count()).isLessThanOrEqualTo(BED.width() * BED.depth());
        }
    }

    @Test
    void irregularIsDeterministicAndVariesWithTheSeed() {
        SiteShaping.Mask first = SiteShaping.irregular(new DemoSite.Rect(-20, -20, 20, 20), 4, 6, 7L);
        SiteShaping.Mask again = SiteShaping.irregular(new DemoSite.Rect(-20, -20, 20, 20), 4, 6, 7L);
        SiteShaping.Mask other = SiteShaping.irregular(new DemoSite.Rect(-20, -20, 20, 20), 4, 6, 8L);
        assertThat(again.points()).isEqualTo(first.points());
        assertThat(other.points()).isNotEqualTo(first.points());
    }

    @Test
    void zeroInsetIsTheWholeRect() {
        assertThat(SiteShaping.irregular(BED, 0, 4, 1L).count()).isEqualTo(BED.width() * BED.depth());
    }

    @Test
    void scatterKeepsSpacingStaysInTheMaskAndRepeats() {
        SiteShaping.Mask area = SiteShaping.Mask.of(new DemoSite.Rect(-30, -30, 30, 30)).minus(new DemoSite.Rect(-5, -5, 5, 5));
        List<SiteShaping.Point> points = SiteShaping.scatter(area, 40, 6.0, new Random(42L));
        assertThat(points).isNotEmpty().hasSizeLessThanOrEqualTo(40);
        for (SiteShaping.Point point : points) {
            assertThat(area.contains(point.x(), point.z())).isTrue();
            for (SiteShaping.Point other : points) {
                if (other != point) {
                    assertThat(Math.hypot(point.x() - other.x(), point.z() - other.z())).isGreaterThanOrEqualTo(6.0);
                }
            }
        }
        assertThat(SiteShaping.scatter(area, 40, 6.0, new Random(42L))).isEqualTo(points);
    }

    @Test
    void scatterOfAnEmptyMaskIsEmpty() {
        assertThat(SiteShaping.scatter(new SiteShaping.Mask(BED), 5, 1.0, new Random(1L))).isEmpty();
    }

    @Test
    void blendRunsFromTheTargetToTheNaturalGround() {
        assertThat(SiteShaping.blendHeight(10, 0, 0, 4)).isZero();
        assertThat(SiteShaping.blendHeight(10, 0, 4, 4)).isEqualTo(10);
        assertThat(SiteShaping.blendHeight(10, 0, 9, 4)).isEqualTo(10);
        int previous = 0;
        for (int distance = 0; distance <= 4; distance++) {
            int height = SiteShaping.blendHeight(10, 0, distance, 4);
            assertThat(height).isGreaterThanOrEqualTo(previous);
            previous = height;
        }
        assertThat(SiteShaping.blendHeight(-3, 2, 2, 4)).isBetween(-3, 2);
    }

    @Test
    void noiseIsDeterministicAndInRange() {
        Random random = new Random(3L);
        for (int sample = 0; sample < 2000; sample++) {
            double x = random.nextDouble() * 200 - 100;
            double z = random.nextDouble() * 200 - 100;
            double value = SiteShaping.noise(11L, x, z);
            assertThat(value).isGreaterThanOrEqualTo(0.0).isLessThan(1.0);
            assertThat(SiteShaping.noise(11L, x, z)).isEqualTo(value);
        }
        assertThat(SiteShaping.noise(11L, 3.0, 4.0)).isNotEqualTo(SiteShaping.noise(12L, 3.0, 4.0));
    }

    @Test
    void ringVisitsEveryBorderColumnOnce() {
        DemoSite.Rect pen = new DemoSite.Rect(-60, -34, -46, -14);
        List<SiteShaping.Point> ring = SiteShaping.ring(pen);
        assertThat(ring).hasSize(2 * (pen.width() + pen.depth()) - 4).doesNotHaveDuplicates();
        for (SiteShaping.Point point : ring) {
            boolean border = point.x() == pen.x1() || point.x() == pen.x2() || point.z() == pen.z1() || point.z() == pen.z2();
            assertThat(border).isTrue();
        }
        assertThat(SiteShaping.ring(new DemoSite.Rect(0, 0, 0, 0))).hasSize(1);
        assertThat(SiteShaping.ring(new DemoSite.Rect(0, 0, 3, 0))).hasSize(4);
    }
}
