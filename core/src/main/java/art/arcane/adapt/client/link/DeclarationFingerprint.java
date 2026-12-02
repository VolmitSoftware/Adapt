package art.arcane.adapt.client.link;

import art.arcane.adapt.AdaptPorts;

import java.util.Map;

/**
 * The hash of each content namespace's declarations, as both sides of a modded connection must agree on. Installed
 * through {@link AdaptPorts}; {@link #NONE} declares nothing.
 */
public interface DeclarationFingerprint {
  DeclarationFingerprint NONE = Map::of;

  static DeclarationFingerprint current() {
    return AdaptPorts.get(DeclarationFingerprint.class, NONE);
  }

  /** Namespace to declaration hash. */
  Map<String, String> namespaces();
}
