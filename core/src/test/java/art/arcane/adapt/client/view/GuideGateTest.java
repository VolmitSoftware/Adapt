package art.arcane.adapt.client.view;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A guide page is open at its level, locked one level short of it and hidden before that; debug mode opens all. */
class GuideGateTest {
  private static final PlayerHeader HEADER = new PlayerHeader(1, 0D, 0, 0, 0L);
  private static final String BINDING = "adapt:golemancy/animus_binding";

  private static GuideView.Entry page(String id, String section, String adaptation, int level) {
    return new GuideView.Entry(id, section, RecipeView.Item.NONE, id, adaptation, level, "", List.of());
  }

  private static PlayerView player(Map<String, Integer> levels, boolean debug) {
    return new PlayerView(HEADER, List.of(), levels, List.of(),
        new PlayerAccess(debug, true, true, List.of(), Map.of()));
  }

  @Test
  void aPageWithoutAnAdaptationIsAlwaysOpen() {
    assertThat(GuideGate.state(page("build", "How to", "", 0), player(Map.of(), false))).isEqualTo(GuideGate.State.OPEN);
  }

  @Test
  void aPageOpensAtItsLevelAndShowsLockedOneLevelShort() {
    GuideView.Entry crook = page("crook", "Items", BINDING, 1);
    GuideView.Entry heart = page("heart", "Items", BINDING, 3);

    assertThat(GuideGate.state(crook, player(Map.of(), false))).isEqualTo(GuideGate.State.LOCKED);
    assertThat(GuideGate.state(crook, player(Map.of(BINDING, 1), false))).isEqualTo(GuideGate.State.OPEN);
    assertThat(GuideGate.state(heart, player(Map.of(BINDING, 1), false))).isEqualTo(GuideGate.State.HIDDEN);
    assertThat(GuideGate.state(heart, player(Map.of(BINDING, 2), false))).isEqualTo(GuideGate.State.LOCKED);
    assertThat(GuideGate.state(heart, player(Map.of(BINDING, 4), false))).isEqualTo(GuideGate.State.OPEN);
  }

  @Test
  void debugModeOpensEveryPage() {
    assertThat(GuideGate.state(page("heart", "Items", BINDING, 3), player(Map.of(), true))).isEqualTo(GuideGate.State.OPEN);
  }

  @Test
  void sectionsKeepFirstAppearanceOrderAndLeaveHiddenPagesOut() {
    GuideView guide = new GuideView("adapt:golemancy", List.of(page("build", "How to", "", 0), page("crook", "Items", BINDING, 1),
        page("wake", "How to", "", 0), page("heart", "Items", BINDING, 3)));

    Map<String, List<GuideView.Entry>> sections = GuideGate.sections(guide, player(Map.of(), false));

    assertThat(sections.keySet()).containsExactly("How to", "Items");
    assertThat(sections.get("How to")).extracting(GuideView.Entry::id).containsExactly("build", "wake");
    assertThat(sections.get("Items")).extracting(GuideView.Entry::id).containsExactly("crook");
  }
}
