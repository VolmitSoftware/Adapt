package art.arcane.adapt.localization.catalog;

import art.arcane.adapt.localization.AdaptKeys;
import art.arcane.volmlib.util.localization.MessageCatalog;
import art.arcane.volmlib.util.localization.TextKey;

/** Text of the Masterwork button, the masterworked skill page and the enhancement lines. */
public final class MasterworkMessages {
  public static final TextKey MASTERWORK = AdaptKeys.text("gui.masterwork.masterwork", "Masterwork");
  public static final TextKey MASTERWORKED = AdaptKeys.text("gui.masterwork.masterworked", "Masterworked");
  public static final TextKey BONUS = AdaptKeys.text("gui.masterwork.bonus", "Adaptations +{levels}");
  public static final TextKey MASTERIES = AdaptKeys.text("gui.masterwork.masteries", "Masteries");
  public static final TextKey CAPSTONE = AdaptKeys.text("gui.masterwork.capstone", "Capstone");
  public static final TextKey OWNED = AdaptKeys.text("gui.masterwork.owned", "Owned");
  public static final TextKey PRICE = AdaptKeys.text("gui.masterwork.price", "{cost} knowledge");
  public static final TextKey NEED_KNOWLEDGE = AdaptKeys.text("gui.masterwork.need_knowledge", "Needs {cost} knowledge");
  public static final TextKey NEED_MASTERIES = AdaptKeys.text("gui.masterwork.need_masteries", "Needs every Mastery");
  public static final TextKey LOCKED = AdaptKeys.text("gui.masterwork.locked", "Locked · {cost} knowledge");
  public static final TextKey PERK = AdaptKeys.text("gui.masterwork.perk", "Perk");
  public static final TextKey PAST_MAX = AdaptKeys.text("gui.masterwork.past_max", "Past max");
  public static final TextKey NO_MUTATION = AdaptKeys.text("gui.masterwork.no_mutation", "Can never be mutated");
  public static final TextKey WHEN_LEARNED = AdaptKeys.text("gui.masterwork.when_learned", "When learned");
  public static final TextKey PROGRESS = AdaptKeys.text("gui.masterwork.progress", "Masterwork {level}/{required}");
  public static final TextKey READY = AdaptKeys.text("gui.masterwork.ready", "Masterwork ready");
  public static final TextKey MUTATED = AdaptKeys.text("gui.masterwork.mutated", "Closed by mutation");
  public static final TextKey UNMASTERWORK = AdaptKeys.text("gui.masterwork.unmasterwork", "Undo masterwork");
  public static final TextKey UNMASTERWORK_CONFIRM = AdaptKeys.text("gui.masterwork.unmasterwork_confirm", "Confirm undo");
  public static final TextKey NO_GAIN = AdaptKeys.text("gui.masterwork.no_gain", "No change");
  public static final TextKey CAP = AdaptKeys.text("gui.masterwork.cap", "Cap {level}");
  public static final TextKey CLOSES = AdaptKeys.text("gui.masterwork.closes", "Closed off");
  public static final TextKey COST = AdaptKeys.text("gui.masterwork.cost", "Cost");
  public static final TextKey COST_LEVEL = AdaptKeys.text("gui.masterwork.cost_level", "Skill level");
  public static final TextKey COST_KNOWLEDGE = AdaptKeys.text("gui.masterwork.cost_knowledge", "Knowledge");
  public static final TextKey ONE_PATH = AdaptKeys.text("gui.masterwork.one_path", "Masterwork or mutate, never both. Permanent.");
  public static final TextKey ANNOUNCE = AdaptKeys.text("gui.masterwork.announce", "{player} masterworked {skill}");

  private MasterworkMessages() {
  }

  public static void addTo(MessageCatalog.Builder builder) {
    builder.add(MASTERWORK);
    builder.add(MASTERWORKED);
    builder.add(BONUS);
    builder.add(MASTERIES);
    builder.add(CAPSTONE);
    builder.add(OWNED);
    builder.add(PRICE);
    builder.add(NEED_KNOWLEDGE);
    builder.add(NEED_MASTERIES);
    builder.add(LOCKED);
    builder.add(PERK);
    builder.add(PAST_MAX);
    builder.add(NO_MUTATION);
    builder.add(WHEN_LEARNED);
    builder.add(PROGRESS);
    builder.add(READY);
    builder.add(MUTATED);
    builder.add(UNMASTERWORK);
    builder.add(UNMASTERWORK_CONFIRM);
    builder.add(NO_GAIN);
    builder.add(CAP);
    builder.add(CLOSES);
    builder.add(COST);
    builder.add(COST_LEVEL);
    builder.add(COST_KNOWLEDGE);
    builder.add(ONE_PATH);
    builder.add(ANNOUNCE);
  }
}
