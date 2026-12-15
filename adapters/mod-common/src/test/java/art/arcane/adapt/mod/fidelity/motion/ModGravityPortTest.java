package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.optics.crossing.GravityEase;
import art.arcane.optics.crossing.GravityFrame;
import art.arcane.optics.gravity.GravityRuntime;
import art.arcane.optics.crossing.GravityLedger;
import art.arcane.optics.crossing.GravityRotations;
import art.arcane.optics.frame.AxisPermutation;
import art.arcane.optics.math.Face;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModGravityPortTest {
    @Test
    void animatedTurnsAndReturnsCarryTheViewWithTheBody() {
        assertEquals(GravityRuntime.DEFAULT, ModGravityPort.turnFlags(0));
        assertEquals(GravityRuntime.FIT, ModGravityPort.turnFlags(8));
        for (Turn turn : Turn.values()) {
            Face target = ModGravityPort.target(turn, Face.S);
            GravityFrame wall = GravityLedger.apply(GravityFrame.WORLD, GravityLedger.LOCAL,
                ModGravityPort.rotationTo(target, Face.S));
            GravityEase out = new GravityEase(GravityFrame.WORLD, wall, 10, 8);
            GravityEase home = new GravityEase(wall, GravityFrame.WORLD, 18, 8);
            assertEquals(0, out.rotation(10).angle(), 1E-6);
            assertEquals(Math.PI / 2, out.rotation(18).angle(), 1E-6);
            assertEquals(out.rotation(18).angle(), home.rotation(18).angle(), 1E-6);
            for (int tick = 0; tick < 8; tick++) {
                assertTrue(out.rotation(10 + tick).angle() < out.rotation(11 + tick).angle());
                assertTrue(home.rotation(18 + tick).angle() > home.rotation(19 + tick).angle());
            }
            assertEquals(0, home.rotation(26).angle(), 1E-6);
        }
    }

    @Test
    void facingSnapsYawToTheNearestQuarter() {
        assertEquals(Face.S, ModGravityPort.facing(10.0F));
        assertEquals(Face.W, ModGravityPort.facing(80.0F));
        assertEquals(Face.N, ModGravityPort.facing(-170.0F));
        assertEquals(Face.E, ModGravityPort.facing(-95.0F));
    }

    @Test
    void wallTurnsPutTheWallInThatDirectionUnderfoot() {
        assertEquals(Face.S, worldDown(Turn.AHEAD, Face.S));
        assertEquals(Face.N, worldDown(Turn.BEHIND, Face.S));
        assertEquals(Face.E, worldDown(Turn.LEFT, Face.S));
        assertEquals(Face.W, worldDown(Turn.RIGHT, Face.S));
    }

    @Test
    void quarterTurnIsTheSmallestRotation() {
        AxisPermutation ahead = ModGravityPort.rotationTo(Face.S, Face.S);
        assertEquals(Face.E, ahead.face(Face.E));
        assertEquals(Face.S, ahead.face(Face.D));
    }

    @Test
    void turnsComposeInTheCurrentFrame() {
        GravityFrame wall = GravityLedger.apply(GravityFrame.WORLD, GravityLedger.LOCAL, ModGravityPort.rotationTo(Face.S, Face.S));
        GravityFrame next = GravityLedger.apply(wall, GravityLedger.LOCAL, ModGravityPort.rotationTo(Face.S, Face.S));
        assertEquals(Face.S, wall.down());
        assertEquals(Face.U, next.down());
    }

    @Test
    void theTurnBackTowardTheWorldFloorIsHomeward() {
        GravityFrame wall = GravityLedger.apply(GravityFrame.WORLD, GravityLedger.LOCAL, ModGravityPort.rotationTo(Face.S, Face.S));
        assertTrue(ModGravityPort.homeward(wall, ModGravityPort.target(Turn.BEHIND, Face.S)));
        assertFalse(ModGravityPort.homeward(wall, ModGravityPort.target(Turn.AHEAD, Face.S)));
        assertFalse(ModGravityPort.homeward(wall, ModGravityPort.target(Turn.LEFT, Face.S)));
        assertFalse(ModGravityPort.homeward(wall, ModGravityPort.target(Turn.RIGHT, Face.S)));
    }

    @Test
    void everyShiftedFrameReachesWorldGravityWithArrowTurnsAlone() {
        for (int index = 0; index < GravityRotations.COUNT; index++) {
            GravityFrame frame = GravityRotations.frame(index);
            if (frame.down() == Face.D) {
                continue;
            }
            for (Face forward : new Face[]{Face.S, Face.W, Face.N, Face.E}) {
                int homeward = homewardTurns(frame, forward);
                if (frame.down() != Face.U) {
                    assertEquals(1, homeward, "one arrow returns from " + frame.down() + " facing " + forward);
                    continue;
                }
                assertEquals(0, homeward);
                GravityFrame wall = GravityLedger.apply(frame, GravityLedger.LOCAL,
                    ModGravityPort.rotationTo(ModGravityPort.target(Turn.AHEAD, forward), forward));
                assertEquals(1, homewardTurns(wall, forward), "a wall turn then one arrow returns from the ceiling");
            }
        }
    }

    @Test
    void orientationRoundTripsEveryFrame() {
        for (int index = 0; index < GravityRotations.COUNT; index++) {
            GravityFrame frame = GravityRotations.frame(index);
            Orientation orientation = ModGravityPort.orientation(frame);
            assertEquals(frame, ModGravityPort.frame(orientation));
            assertEquals(ModGravityPort.blockFace(frame.down()), orientation.downFace());
        }
        assertTrue(ModGravityPort.orientation(GravityFrame.WORLD).isWorld());
        assertEquals(Orientation.WORLD, ModGravityPort.orientation(GravityFrame.WORLD));
        assertEquals(Face.E, ModGravityPort.face(BlockFace.EAST));
    }

    @Test
    void gravityActIsAPressThenARelease() {
        Id ahead = Id.adapt("architect/gravity_ahead");
        List<MotionFrame.KeyAct> keys = ModGravityPort.tap(new MotionFrame.GravityAct(ahead, 0));
        assertEquals(List.of(new MotionFrame.KeyAct(ahead, true, false), new MotionFrame.KeyAct(ahead, false, false)), keys);
    }

    private static int homewardTurns(GravityFrame frame, Face forward) {
        int count = 0;
        for (Turn turn : Turn.values()) {
            if (ModGravityPort.homeward(frame, ModGravityPort.target(turn, forward))) {
                count++;
            }
        }
        return count;
    }

    private static Face worldDown(Turn turn, Face forward) {
        AxisPermutation rotation = ModGravityPort.rotationTo(ModGravityPort.target(turn, forward), forward);
        return GravityLedger.apply(GravityFrame.WORLD, GravityLedger.LOCAL, rotation).down();
    }
}
