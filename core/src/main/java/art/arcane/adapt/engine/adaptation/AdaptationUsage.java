package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.util.common.format.C;

import java.util.List;

/**
 * The usage line shown under an adaptation's description. A modded server leaves it out for an adaptation a key
 * binding activates, since its clients show the binding instead.
 */
public final class AdaptationUsage {
  public static final String BULLET = "• ";

  private AdaptationUsage() {
  }

  /** The usage {@code adaptation} shows, or empty when it declares none or a modded server shows its key instead. */
  public static String shown(Adaptation<?> adaptation) {
    boolean modded = ClientUiService.modded();
    return shown(adaptation.getUsage(), modded, modded && keyed(adaptation));
  }

  static String shown(String usage, boolean modded, boolean keyed) {
    return modded && keyed || usage == null ? "" : usage.trim();
  }

  /** Whether a declared binding activates {@code adaptation} or, for a mutated adaptation, the signature it runs. */
  static boolean keyed(Adaptation<?> adaptation) {
    if (DeclarationLog.bound(adaptation.getId())) {
      return true;
    }
    return adaptation instanceof MutationAdaptation mutated && DeclarationLog.bound(Signature.id(mutated.getSlot()));
  }

  /** The usage as one chest lore line, or no line when there is nothing to show. */
  public static List<String> lore(Adaptation<?> adaptation) {
    return lore(shown(adaptation));
  }

  static List<String> lore(String usage) {
    return usage.isEmpty() ? List.of() : List.of(C.DARK_GRAY + BULLET + C.GRAY + usage);
  }
}
