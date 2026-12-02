package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.AimArc;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrajectorySightCueTest {
    private static final int ARCHER = 4_102;

    @Test
    void onlyTheArcherSeesTheirSight() {
        RangedCues.trajectorySight(kit(false));
        assertFalse(AimArc.shown(), "another player's sight drew an arc from this viewer's eyes");

        RangedCues.trajectorySight(kit(true));
        assertTrue(AimArc.shown());
    }

    private static CueKit kit(boolean self) {
        return new CueKit(new Viewer(self), 0, 1, true, new Vec3(0.0D, 64.0D, 0.0D), FxArgs.builder().flag("drawn", true)
                .build(), ARCHER, Id.adapt("ranged"), new Random(1));
    }

    private record Viewer(boolean archer) implements CueKit.Sink {
        @Override
        public boolean self(int entityId) {
            return archer && entityId == ARCHER;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
        }

        @Override
        public boolean known(Id particle) {
            return true;
        }

        @Override
        public double density() {
            return 1.0D;
        }

        @Override
        public Vec3 motion(int entityId) {
            return null;
        }

        @Override
        public Vec3 look(int entityId) {
            return null;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }
    }
}
