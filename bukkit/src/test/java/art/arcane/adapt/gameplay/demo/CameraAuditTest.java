package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.demo.CameraAudit.Vec;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CameraAuditTest {
    @Test
    void directionsFollowMinecraftYawAndPitch() {
        assertVec(CameraAudit.direction(180, 0), new Vec(0, 0, -1));
        assertVec(CameraAudit.direction(90, 0), new Vec(-1, 0, 0));
        assertVec(CameraAudit.direction(0, 90), new Vec(0, -1, 0));
        double[] look = CameraAudit.facing(new Vec(6, 1.62, 0.5), new Vec(0.5, 1.0, 0.5));
        assertThat(look[0]).isCloseTo(90.0, within(1e-9));
        assertThat(look[1]).isGreaterThan(0);
    }

    @Test
    void theFrameSpansTheFieldOfViewAndTheUpperHalfLooksUp() {
        List<Vec> full = CameraAudit.frame(180, 0, 24, 14, false);
        assertThat(full).hasSize(24 * 14);
        double top = full.stream().mapToDouble(Vec::y).max().orElseThrow();
        assertThat(Math.toDegrees(Math.asin(top))).isCloseTo(35.0 * 13.0 / 14.0, within(1.5));
        List<Vec> upper = CameraAudit.frame(180, 0, 32, 9, true);
        assertThat(upper).allMatch(ray -> ray.y() > 0);
        List<Vec> east = CameraAudit.frame(180, 0, 2, 1, false);
        assertThat(east.get(1).x()).isGreaterThan(0);
        assertThat(east.get(0).x()).isLessThan(0);
    }

    @Test
    void theBandEyeIsSixBlocksTowardTheBandCentre() {
        Vec eye = CameraAudit.bandEye(new Vec(0.5, 0, 0.5), new DemoSite.Rect(4, -10, 16, 10));
        assertThat(eye.x()).isCloseTo(6.5, within(1e-9));
        assertThat(eye.y()).isCloseTo(1.62, within(1e-9));
        assertThat(eye.z()).isCloseTo(0.5, within(1e-9));
    }

    @Test
    void verdicts() {
        assertThat(CameraAudit.wallFails(1.5, false)).isTrue();
        assertThat(CameraAudit.wallFails(1.5, true)).isFalse();
        assertThat(CameraAudit.wallFails(-1, false)).isFalse();
        assertThat(CameraAudit.wallFails(3.0, false)).isFalse();
        assertThat(CameraAudit.nearFails(0.2)).isTrue();
        assertThat(CameraAudit.nearFails(0.1)).isFalse();
        assertThat(CameraAudit.skyFails(CameraAudit.SKY_LIMIT + 0.01)).isTrue();
        assertThat(CameraAudit.lightFails(5.0)).isTrue();
        assertThat(CameraAudit.lightFails(8.0)).isFalse();
        assertThat(CameraAudit.share(3, 12)).isEqualTo(0.25);
    }

    private static void assertVec(Vec actual, Vec expected) {
        assertThat(actual.x()).isCloseTo(expected.x(), within(1e-9));
        assertThat(actual.y()).isCloseTo(expected.y(), within(1e-9));
        assertThat(actual.z()).isCloseTo(expected.z(), within(1e-9));
    }
}
