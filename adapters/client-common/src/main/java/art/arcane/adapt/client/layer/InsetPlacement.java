package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;

/**
 * Where an inset card sits in body space (facing the body's front, z toward the back): its centre height, its depth off
 * the body face and its half size. A card is 0.4 across on an iron golem and scales with body width; each further
 * inset at the same anchor sits 0.005 further out so stacked cards never z-fight.
 */
record InsetPlacement(float y, float z, float halfSize, boolean back) {
    private static final float IRON_GOLEM_HALF_WIDTH = 0.7F;
    private static final float IRON_GOLEM_HALF_SIZE = 0.2F;
    private static final float FACE_GAP = 0.01F;
    private static final float STACK_GAP = 0.005F;

    static InsetPlacement of(LayerLook.Anchor anchor, float height, float half, int depth) {
        float halfSize = IRON_GOLEM_HALF_SIZE * half / IRON_GOLEM_HALF_WIDTH;
        float out = half + FACE_GAP + (depth * STACK_GAP);
        if (anchor == LayerLook.Anchor.BACK) {
            return new InsetPlacement(height * 0.62F, out, halfSize, true);
        }
        return new InsetPlacement(height * 0.55F, -out, halfSize, false);
    }
}
