package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.link.FidelityChannels;

/**
 * Per-viewer entity glow in priority layers: each viewer sees the colour of the highest layer set on an entity.
 * The fallback is {@link LayeredViewerGlow} on the viewer SPI; Bukkit installs its glow coordinator so layers set by
 * Bukkit-side skills and core code share one stack. Once a fidelity transport is installed, viewers whose client draws
 * marks get exact-colour outlines instead.
 */
public interface ViewerGlowPort extends art.arcane.adapt.api.viewer.ViewerGlowPort {
  ViewerGlowPort NONE = LayeredViewerGlow.INSTANCE;

  static ViewerGlowPort current() {
    ViewerGlowPort installed = AdaptPorts.get(ViewerGlowPort.class, NONE);
    if (!AdaptPorts.isInstalled(FidelityChannels.Transport.class)) {
      return installed;
    }
    return MarkedPorts.glow(installed);
  }
}
