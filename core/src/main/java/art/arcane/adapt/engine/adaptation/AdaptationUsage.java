package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.UpgradeMessages;
import art.arcane.adapt.util.common.format.C;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * The usage line shown under an adaptation's description. A modded server leaves it out for an adaptation a key
 * binding activates, since its clients show the binding instead.
 */
public final class AdaptationUsage {
  public static final String BULLET = "• ";

  private AdaptationUsage() {
  }

  /**
   * The usage {@code adaptation} shows, or empty when it declares none or a modded server shows its key instead. An
   * upgrade follows its own usage with the usage of each original it replaces and shows, one per line.
   */
  public static String shown(Adaptation<?> adaptation) {
    boolean modded = ClientUiService.modded();
    String own = shown(adaptation.getUsage(), modded, modded && keyed(adaptation));
    if (!(adaptation instanceof SkillUpgrade<?> upgrade)) {
      return own;
    }
    String replaced = replaced(upgrade, modded);
    return own.isEmpty() ? replaced : replaced.isEmpty() ? own : own + "\n" + replaced;
  }

  /** Each replaced original's shown usage led by its name, one per line; empty when none shows one. */
  static String replaced(SkillUpgrade<?> upgrade, boolean modded) {
    if (upgrade.getSkill() == null) {
      return "";
    }
    List<String> lines = new ArrayList<>(3);
    for (Adaptation<?> original : upgrade.getSkill().getAdaptations()) {
      if (!upgrade.isSource(original) || !upgrade.showsUsageOf(original)) {
        continue;
      }
      String usage = shown(original.getUsage(), modded, modded && keyed(original));
      if (!usage.isEmpty()) {
        lines.add(AdaptLanguage.text(UpgradeMessages.SOURCE_USAGE,
            trusted("adaptation", C.stripColor(original.getDisplayName())), trusted("usage", usage)));
      }
    }
    return String.join("\n", lines);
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
    List<String> lines = new ArrayList<>(1);
    for (String line : usage.split("\n")) {
      if (!line.isBlank()) {
        lines.add(C.DARK_GRAY + BULLET + C.GRAY + line);
      }
    }
    return lines;
  }
}
