package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.field.FieldSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldGeometryTest {
    @Test
    void domeHoldsTheUpperHalfOnly() {
        assertTrue(FieldGeometry.contains(FieldSpec.Shape.DOME, 4.0D, 4.0D, 0.0D, 0.0D, 0.0D));
        assertTrue(FieldGeometry.contains(FieldSpec.Shape.DOME, 4.0D, 4.0D, 2.0D, 3.0D, 0.0D));
        assertFalse(FieldGeometry.contains(FieldSpec.Shape.DOME, 4.0D, 4.0D, 0.0D, -0.5D, 0.0D));
        assertFalse(FieldGeometry.contains(FieldSpec.Shape.DOME, 4.0D, 4.0D, 3.0D, 3.0D, 0.0D));
    }

    @Test
    void sphereHoldsBelowTheCentre() {
        assertTrue(FieldGeometry.contains(FieldSpec.Shape.SPHERE, 4.0D, 4.0D, 0.0D, -3.9D, 0.0D));
        assertFalse(FieldGeometry.contains(FieldSpec.Shape.SPHERE, 4.0D, 4.0D, 0.0D, -4.1D, 0.0D));
    }

    @Test
    void cylinderAndBoxUseTheirHeight() {
        assertTrue(FieldGeometry.contains(FieldSpec.Shape.CYLINDER, 3.0D, 10.0D, 2.0D, 9.0D, 2.0D));
        assertFalse(FieldGeometry.contains(FieldSpec.Shape.CYLINDER, 3.0D, 10.0D, 2.5D, 1.0D, 2.5D));
        assertTrue(FieldGeometry.contains(FieldSpec.Shape.BOX, 3.0D, 10.0D, 2.9D, 9.0D, -2.9D));
        assertFalse(FieldGeometry.contains(FieldSpec.Shape.BOX, 3.0D, 10.0D, 0.0D, 10.5D, 0.0D));
    }

    @Test
    void zeroRadiusHoldsNothing() {
        assertFalse(FieldGeometry.contains(FieldSpec.Shape.SPHERE, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D));
    }

    @Test
    void boundsCoverEveryShape() {
        assertArrayEquals(new double[] {4.0D, 0.0D, 4.0D}, FieldGeometry.bounds(FieldSpec.Shape.DOME, 4.0D, 9.0D));
        assertArrayEquals(new double[] {4.0D, 4.0D, 4.0D}, FieldGeometry.bounds(FieldSpec.Shape.SPHERE, 4.0D, 9.0D));
        assertArrayEquals(new double[] {4.0D, 0.0D, 9.0D}, FieldGeometry.bounds(FieldSpec.Shape.BOX, 4.0D, 9.0D));
    }
}
