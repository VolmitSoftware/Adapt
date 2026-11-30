package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which guide pages a player sees: a page is open once the player has its adaptation at its level, locked while one
 * level short of it, and hidden before that. Debug mode opens every page.
 */
public final class GuideGate {
  private GuideGate() {
  }

  public enum State {
    OPEN,
    LOCKED,
    HIDDEN
  }

  public static State state(GuideView.Entry entry, PlayerView player) {
    if (!entry.gated() || CatalogIndex.access(player).debug()) {
      return State.OPEN;
    }
    int level = CatalogIndex.level(player, entry.adaptationId());
    if (level >= entry.level()) {
      return State.OPEN;
    }
    return entry.level() - level == 1 ? State.LOCKED : State.HIDDEN;
  }

  /** The pages {@code player} sees, in list order. */
  public static List<GuideView.Entry> shown(GuideView guide, PlayerView player) {
    List<GuideView.Entry> shown = new ArrayList<>();
    for (GuideView.Entry entry : guide.entries()) {
      if (state(entry, player) != State.HIDDEN) {
        shown.add(entry);
      }
    }
    return shown;
  }

  /** The pages {@code player} sees, grouped under their sections in the order the sections first appear. */
  public static Map<String, List<GuideView.Entry>> sections(GuideView guide, PlayerView player) {
    Map<String, List<GuideView.Entry>> sections = new LinkedHashMap<>();
    for (GuideView.Entry entry : shown(guide, player)) {
      sections.computeIfAbsent(entry.section(), (String ignored) -> new ArrayList<>()).add(entry);
    }
    return sections;
  }
}
