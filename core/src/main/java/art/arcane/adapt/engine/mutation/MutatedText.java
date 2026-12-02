package art.arcane.adapt.engine.mutation;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextKeys;
import art.arcane.adapt.engine.mutation.pair.PairRegistry;
import art.arcane.adapt.localization.AdaptKeys;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.MutatedMessages;
import art.arcane.adapt.platform.value.Id;
import art.arcane.volmlib.util.localization.MessageKey;
import art.arcane.volmlib.util.localization.TextKey;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Mutation names and texts for any pair of skills, in English or in the viewer's language. A mutation's name is
 * composed from the templates in {@link MutatedMessages} and each parent's own words: its kit's, else its messages by
 * convention, else its name; a name an installed addon claimed for the pair replaces it. Each ability's name and
 * description are its signature's messages.
 */
public final class MutatedText {
  /** The catalog's English text of each part. */
  public static final Words ENGLISH = TextKey::english;
  /** Each part in the language of the player the text is being rendered for. */
  public static final Words VIEWER = AdaptLanguage::template;

  private MutatedText() {
  }

  /** Reads the raw text of one part. */
  @FunctionalInterface
  public interface Words {
    String text(TextKey key);
  }

  /** The two parents of a mutation and the claims installed addons made on pairs. */
  public record Parents(Skill<?> lead, Skill<?> partner, PairRegistry claims) {
    public Parents {
      Objects.requireNonNull(lead, "lead");
      Objects.requireNonNull(partner, "partner");
      Objects.requireNonNull(claims, "claims");
    }

    public SkillPair pair() {
      return new SkillPair(lead.getId(), partner.getId());
    }

    public MutationSlot slot(AbilitySlot ability) {
      return new MutationSlot(pair(), ability);
    }
  }

  /** The mutation's name: the name an addon gave the pair, else the partner's adjective with the lead's noun. */
  public static String mutationName(Words words, Parents parents) {
    Optional<PairRegistry.Claim<Text>> claimed = parents.claims().name(parents.pair());
    if (claimed.isPresent()) {
      return text(words, claimed.get().value());
    }
    return words.text(MutatedMessages.MUTATION_NAME)
        .replace("{adjective}", adjective(words, parents.partner()))
        .replace("{noun}", noun(words, parents.lead()));
  }

  /** What a mutated skill is: its two parents and which one leads. */
  public static String skillDescription(Words words, Parents parents) {
    return words.text(MutatedMessages.SKILL)
        .replace("{lead}", skillName(words, parents.lead()))
        .replace("{partner}", skillName(words, parents.partner()));
  }

  /** The ability's name: its signature's; shown as missing when no signature claims the slot. */
  public static String name(Words words, Parents parents, AbilitySlot ability) {
    return signatureMessage(words, parents, ability, ".name");
  }

  /** The ability's description: its signature's; shown as missing when no signature claims the slot. */
  public static String description(Words words, Parents parents, AbilitySlot ability) {
    return signatureMessage(words, parents, ability, ".description");
  }

  /** How to use the ability with vanilla controls: its signature's {@code .usage}, or empty when it declares none. */
  public static String usage(Words words, Parents parents, AbilitySlot ability) {
    MutationSlot slot = parents.slot(ability);
    Optional<String> owner = parents.claims().signature(slot).map(PairRegistry.Claim::owner);
    TextKey key = owner.isPresent() ? declared(pairKey(owner.get(), slot) + ".usage") : null;
    return key == null ? "" : words.text(key);
  }

  /** The skill's Fuel by name, such as Swords Fuel. */
  public static String fuelName(Words words, Skill<?> skill) {
    return words.text(MutatedMessages.FUEL_NAME).replace("{skill}", skillName(words, skill));
  }

  /**
   * What the skill's Fuel costs: its message by convention ({@code adapt.mutated.fuel.<path>.description} for Adapt's
   * skills, {@link TextKeys#fuel} for an addon's), or the generic phrase of a skill with no kit.
   */
  public static String fuelPhrase(Words words, Skill<?> skill) {
    if (skill.getMutationKit().isEmpty()) {
      return words.text(MutatedMessages.DEFAULT_FUEL);
    }
    Id id = skill.getId();
    return message(words, builtIn(id) ? AdaptKeys.id("mutated.fuel." + id.path() + ".description") : TextKeys.fuel(id));
  }

  /** The skill's name as mutations show it. */
  public static String skillName(Words words, Skill<?> skill) {
    Id id = skill.getId();
    TextKey key = declared(builtIn(id) ? AdaptKeys.id("mutated.skill." + id.path()) : TextKeys.skill(id) + ".name");
    return key == null ? skill.getLocalizedName() : words.text(key);
  }

  /**
   * The key prefix of the messages of a claimed slot ({@code .name}, {@code .description}, {@code .lore1}...): Adapt's
   * own claims on pairs of its own skills keep {@code adapt.mutated.signature.<lead>.<partner>.<slot>}, any other
   * claim is under {@link TextKeys#pair} in the claiming namespace.
   */
  public static String pairKey(String owner, MutationSlot slot) {
    SkillPair pair = slot.pair();
    if (Id.ADAPT.equals(owner) && builtIn(pair.lead()) && builtIn(pair.partner())) {
      return AdaptKeys.id("mutated.signature." + pair.lead().path() + "." + pair.partner().path() + "."
          + slot.adaptationKey());
    }
    return TextKeys.pair(owner, slot);
  }

  /** The noun the skill gives a mutation it leads. */
  public static String noun(Words words, Skill<?> skill) {
    return word(words, skill, MutationKit::noun, "noun");
  }

  /** The adjective the skill gives a mutation it joins as partner. */
  public static String adjective(Words words, Skill<?> skill) {
    return word(words, skill, MutationKit::adjective, "adjective");
  }

  /** The message {@code id} in {@code words}; a key no bundle declares shows as missing. */
  public static String message(Words words, String id) {
    TextKey key = declared(id);
    return key == null ? AdaptLanguage.missing(id) : words.text(key);
  }

  private static String signatureMessage(Words words, Parents parents, AbilitySlot ability, String suffix) {
    MutationSlot slot = parents.slot(ability);
    Optional<String> owner = parents.claims().signature(slot).map(PairRegistry.Claim::owner);
    return owner.isPresent() ? message(words, pairKey(owner.get(), slot) + suffix)
        : AdaptLanguage.missing(pairKey(Id.ADAPT, slot) + suffix);
  }

  private static String word(Words words, Skill<?> skill, Function<MutationKit, Optional<Text>> given, String part) {
    Optional<Text> named = skill.getMutationKit().flatMap(given);
    if (named.isPresent()) {
      return text(words, named.get());
    }
    Id id = skill.getId();
    TextKey key = declared(builtIn(id) ? AdaptKeys.id("mutated." + part + "." + id.path())
        : TextKeys.skill(id) + ".mutated." + part);
    return key == null ? skillName(words, skill) : words.text(key);
  }

  /** {@code text} with its arguments in place; a key no bundle declares shows as missing. */
  private static String text(Words words, Text text) {
    if (text.isLiteral()) {
      return text.literal();
    }
    String shown = message(words, text.key());
    for (Text.Argument argument : text.arguments()) {
      String value = argument.value() instanceof Text nested ? text(words, nested) : String.valueOf(argument.value());
      shown = shown.replace("{" + argument.name() + "}", value);
    }
    return shown;
  }

  private static @Nullable TextKey declared(String id) {
    MessageKey key = AdaptLanguage.declared(id);
    return key instanceof TextKey text ? text : null;
  }

  private static boolean builtIn(Id skill) {
    return Id.ADAPT.equals(skill.namespace());
  }
}
