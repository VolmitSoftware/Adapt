package art.arcane.adapt.client.world;

/** Where a batch's vertices land once the draw has moved the pose from the camera to the batch's origin. */
public final class BatchPoints {
    private BatchPoints() {
    }

    /** The batch's vertices as the draw places them: x, y, z from the camera, then u, v. */
    public static float[] fromCamera(WorldMeshes.Batch batch, double cameraX, double cameraY, double cameraZ) {
        float[] vertices = batch.vertices().clone();
        for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
            vertices[at] = (float) (batch.originX() - cameraX + vertices[at]);
            vertices[at + 1] = (float) (batch.originY() - cameraY + vertices[at + 1]);
            vertices[at + 2] = (float) (batch.originZ() - cameraZ + vertices[at + 2]);
        }
        return vertices;
    }
}
