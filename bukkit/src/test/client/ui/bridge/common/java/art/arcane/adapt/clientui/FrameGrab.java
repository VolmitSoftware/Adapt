package art.arcane.adapt.clientui;

import net.minecraft.client.Minecraft;

/** Footage readback. The 26.4 layer replaces this file; other targets have no fixed-step capture. */
final class FrameGrab {
    private FrameGrab() {
    }

    static Footage.FrameReader open(Minecraft client, int buffers) {
        throw new IllegalStateException("Footage capture runs only on the 26.4 bridge, not " + BuildInfo.MINECRAFT);
    }
}
