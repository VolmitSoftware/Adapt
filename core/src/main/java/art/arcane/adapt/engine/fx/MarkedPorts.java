package art.arcane.adapt.engine.fx;

/** One mark-routing wrapper per installed display and glow port, rebuilt only when the installed port changes. */
final class MarkedPorts {
  private static volatile MarkedDisplays displays;
  private static volatile MarkedGlow glow;

  private MarkedPorts() {
  }

  static ViewerDisplayPort displays(ViewerDisplayPort installed) {
    MarkedDisplays current = displays;
    if (current == null || current.delegate() != installed) {
      current = new MarkedDisplays(installed, MarkFrames.INSTANCE);
      displays = current;
    }
    return current;
  }

  static ViewerGlowPort glow(ViewerGlowPort installed) {
    MarkedGlow current = glow;
    if (current == null || current.delegate() != installed) {
      current = new MarkedGlow(installed);
      glow = current;
    }
    return current;
  }
}
