package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.optics.crossing.GravityFrame;
import art.arcane.optics.crossing.GravityLedger;
import art.arcane.optics.crossing.GravityRotations;
import art.arcane.optics.frame.AxisPermutation;
import art.arcane.optics.math.Face;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModGravityPortTest {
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
        assertEquals(Face.U, worldDown(Turn.FLIP, Face.S));
    }

    @Test
    void flipKeepsTheFacingAxis() {
        AxisPermutation flip = ModGravityPort.rotationTo(Face.U, Face.N);
        assertEquals(Face.N, flip.face(Face.N));
        assertEquals(Face.U, flip.face(Face.D));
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
        Id flip = Id.adapt("architect/gravity_flip");
        List<MotionFrame.KeyAct> keys = ModGravityPort.tap(new MotionFrame.GravityAct(flip, 0));
        assertEquals(List.of(new MotionFrame.KeyAct(flip, true, false), new MotionFrame.KeyAct(flip, false, false)), keys);
    }

    private static Face worldDown(Turn turn, Face forward) {
        AxisPermutation rotation = ModGravityPort.rotationTo(ModGravityPort.target(turn, forward), forward);
        return GravityLedger.apply(GravityFrame.WORLD, GravityLedger.LOCAL, rotation).down();
    }
}
