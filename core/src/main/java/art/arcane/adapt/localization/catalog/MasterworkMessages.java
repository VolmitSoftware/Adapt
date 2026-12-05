package art.arcane.adapt.localization.catalog;

import art.arcane.adapt.localization.AdaptKeys;
import art.arcane.volmlib.util.localization.MessageCatalog;
import art.arcane.volmlib.util.localization.TextKey;

/** Text of the Masterwork button, the masterworked skill page and the enhancement lines. */
public final class MasterworkMessages {
  public static final TextKey MASTERWORK = AdaptKeys.text("gui.masterwork.masterwork", "Masterwork");
  public static final TextKey MASTERWORKED = AdaptKeys.text("gui.masterwork.masterworked", "Masterworked");
  public static final TextKey BONUS = AdaptKeys.text("gui.masterwork.bonus", "Adaptations +{levels}");
  public static final TextKey GROUPED = AdaptKeys.text("gui.masterwork.grouped", "Grouped: {groups}");
  public static final TextKey PERK = AdaptKeys.text("gui.masterwork.perk", "Perk");
  public static final TextKey PAST_MAX = AdaptKeys.text("gui.masterwork.past_max", "Past max");
  public static final TextKey NO_MUTATION = AdaptKeys.text("gui.masterwork.no_mutation", "Closes mutation");
  public static final TextKey WHEN_LEARNED = AdaptKeys.text("gui.masterwork.when_learned", "When learned");
  public static final TextKey PROGRESS = AdaptKeys.text("gui.masterwork.progress", "Masterwork {level}/{required}");
  public static final TextKey READY = AdaptKeys.text("gui.masterwork.ready", "Masterwork ready");
  public static final TextKey MUTATED = AdaptKeys.text("gui.masterwork.mutated", "Mutated");
  public static final TextKey UNMASTERWORK = AdaptKeys.text("gui.masterwork.unmasterwork", "Undo masterwork");
  public static final TextKey UNMASTERWORK_CONFIRM = AdaptKeys.text("gui.masterwork.unmasterwork_confirm", "Confirm undo");
  public static final TextKey NO_GAIN = AdaptKeys.text("gui.masterwork.no_gain", "No change");
  public static final TextKey CAP = AdaptKeys.text("gui.masterwork.cap", "Cap {level}");
  public static final TextKey CLOSES = AdaptKeys.text("gui.masterwork.closes", "Closed off");
  public static final TextKey ANNOUNCE = AdaptKeys.text("gui.masterwork.announce", "{player} masterworked {skill}");

  private MasterworkMessages() {
  }

  public static void addTo(MessageCatalog.Builder builder) {
    builder.add(MASTERWORK);
    builder.add(MASTERWORKED);
    builder.add(BONUS);
    builder.add(GROUPED);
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
    builder.add(ANNOUNCE);
  }
}
