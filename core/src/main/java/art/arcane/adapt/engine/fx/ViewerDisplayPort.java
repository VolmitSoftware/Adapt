package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.client.link.FidelityChannels;

/**
 * Block displays only one player can see, grouped by channel (normally the adaptation name) and key. The
 * fallback is {@link PrivateBlockDisplays}, built on the display and viewer SPI; Bukkit installs its
 * display director. Once a fidelity transport is installed, viewers whose client draws marks get marks instead.
 */
public interface ViewerDisplayPort extends art.arcane.adapt.api.viewer.ViewerDisplayPort {
  ViewerDisplayPort NONE = PrivateBlockDisplays.INSTANCE;

  static ViewerDisplayPort current() {
    ViewerDisplayPort installed = AdaptPorts.get(ViewerDisplayPort.class, NONE);
    if (!AdaptPorts.isInstalled(FidelityChannels.Transport.class)) {
      return installed;
    }
    return MarkedPorts.displays(installed);
  }
}
