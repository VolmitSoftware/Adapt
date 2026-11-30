package art.arcane.adapt.localization.catalog;

import art.arcane.adapt.localization.AdaptKeys;
import art.arcane.volmlib.util.localization.MessageCatalog;
import art.arcane.volmlib.util.localization.TextKey;

import java.util.List;

/**
 * The parts mutation names are composed from (see {@link art.arcane.adapt.engine.mutation.MutatedText}), the stat
 * labels of the abilities, the list of kept originals, and the name and generic phrase of a Fuel. Each skill's words
 * and each ability's texts are the content's own messages. A translation translates these parts, never a composed
 * pair.
 */
public final class MutatedMessages {
  public static final TextKey STAT_STRENGTH = AdaptKeys.text("mutated.stat.strength", "Strength");
  public static final TextKey STAT_COOLDOWN = AdaptKeys.text("mutated.stat.cooldown", "Cooldown");
  public static final TextKey KEPT = AdaptKeys.text("mutated.kept", "Kept without learning");
  public static final TextKey KEPT_ADAPTATION = AdaptKeys.text("mutated.kept_adaptation", "{adaptation} {level}");
  public static final TextKey KEPT_LIST = AdaptKeys.text("mutated.kept_list", "Kept without learning: {adaptations}.");
  public static final TextKey KEPT_STATE = AdaptKeys.text("mutated.kept_state", "Kept at level {level}");
  public static final TextKey RAISED_STATE = AdaptKeys.text("mutated.raised_state", "Kept at level {kept}, raised to {level}");
  public static final TextKey LENT_STATE = AdaptKeys.text("mutated.lent_state", "Lent level {level} by {upgrade}");
  public static final TextKey MUTATION_NAME = AdaptKeys.text("mutated.name.mutation", "{adjective} {noun}");
  public static final TextKey FUEL_NAME = AdaptKeys.text("mutated.name.fuel", "{skill} Fuel");
  public static final TextKey DEFAULT_FUEL = AdaptKeys.text("mutated.default.fuel", "a little hunger");
  public static final TextKey SKILL = AdaptKeys.text("mutated.template.skill",
      "{lead} and {partner} in one skill: {lead} leads, {partner} is bound to it, and both bring their upgrades.");

  private static final List<TextKey> ALL = List.of(STAT_STRENGTH, STAT_COOLDOWN, KEPT, KEPT_ADAPTATION, KEPT_LIST,
      KEPT_STATE, RAISED_STATE, LENT_STATE, MUTATION_NAME, FUEL_NAME, DEFAULT_FUEL, SKILL);

  private MutatedMessages() {
  }

  public static void addTo(MessageCatalog.Builder builder) {
    for (TextKey key : ALL) {
      builder.add(key);
    }
  }
}
