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
  public static final TextKey PROGRESS = AdaptKeys.text("gui.masterwork.progress", "Masterwork {level}/{required}");
  public static final TextKey READY = AdaptKeys.text("gui.masterwork.ready", "Masterwork ready");
  public static final TextKey MUTATED = AdaptKeys.text("gui.masterwork.mutated", "Mutated");
  public static final TextKey UNMASTERWORK = AdaptKeys.text("gui.masterwork.unmasterwork", "Undo masterwork");
  public static final TextKey UNMASTERWORK_CONFIRM = AdaptKeys.text("gui.masterwork.unmasterwork_confirm", "Confirm undo");
  public static final TextKey ANNOUNCE = AdaptKeys.text("gui.masterwork.announce", "{player} masterworked {skill}");

  private MasterworkMessages() {
  }

  public static void addTo(MessageCatalog.Builder builder) {
    builder.add(MASTERWORK);
    builder.add(MASTERWORKED);
    builder.add(BONUS);
    builder.add(GROUPED);
    builder.add(PROGRESS);
    builder.add(READY);
    builder.add(MUTATED);
    builder.add(UNMASTERWORK);
    builder.add(UNMASTERWORK_CONFIRM);
    builder.add(ANNOUNCE);
  }
}
