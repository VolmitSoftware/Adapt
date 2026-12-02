package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.util.common.format.C;

import java.util.List;

/**
 * The usage line shown under an adaptation's description on vanilla-control screens. A modded server shows none: its
 * clients show the key binding instead.
 */
public final class AdaptationUsage {
  public static final String BULLET = "• ";

  private AdaptationUsage() {
  }

  /** The usage {@code adaptation} shows, or empty when it declares none or the server is modded. */
  public static String shown(Adaptation<?> adaptation) {
    return shown(adaptation.getUsage(), ClientUiService.modded());
  }

  static String shown(String usage, boolean modded) {
    return modded || usage == null ? "" : usage.trim();
  }

  /** The usage as one chest lore line, or no line when there is nothing to show. */
  public static List<String> lore(Adaptation<?> adaptation) {
    return lore(shown(adaptation));
  }

  static List<String> lore(String usage) {
    return usage.isEmpty() ? List.of() : List.of(C.DARK_GRAY + BULLET + C.GRAY + usage);
  }
}
