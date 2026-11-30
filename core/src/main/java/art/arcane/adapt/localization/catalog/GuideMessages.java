package art.arcane.adapt.localization.catalog;

import art.arcane.adapt.localization.AdaptKeys;
import art.arcane.volmlib.util.localization.MessageCatalog;
import art.arcane.volmlib.util.localization.TextKey;

/** The engine's words around a skill's guide pages; the pages' own text belongs to the skill's messages. */
public final class GuideMessages {
  public static final TextKey TITLE = AdaptKeys.text("guide.title", "Guide");
  public static final TextKey UNLOCK = AdaptKeys.text("guide.unlock", "Unlocks with {adaptation}");
  public static final TextKey UNLOCKS_SECTION = AdaptKeys.text("guide.unlocks.section", "Progress");
  public static final TextKey UNLOCKS_TITLE = AdaptKeys.text("guide.unlocks.title", "What unlocks what");

  private GuideMessages() {
  }

  public static void addTo(MessageCatalog.Builder builder) {
    builder.add(TITLE);
    builder.add(UNLOCK);
    builder.add(UNLOCKS_SECTION);
    builder.add(UNLOCKS_TITLE);
  }
}
