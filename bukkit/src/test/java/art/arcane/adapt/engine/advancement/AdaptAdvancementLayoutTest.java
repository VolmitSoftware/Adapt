package art.arcane.adapt.engine.advancement;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptAdvancementLayoutTest {

  @Test
  @DisplayName("a skill's adaptations fit the window around the root")
  void firstLevelFitsTheWindow() {
    List<AdaptAdvancement> branches = new ArrayList<>();
    for (int index = 0; index < 20; index++) {
      branches.add(node("branch-" + index, node("leaf-" + index)));
    }
    AdaptAdvancement root = node("root", branches.toArray(new AdaptAdvancement[0]));

    Map<AdaptAdvancement, AdaptAdvancement.LayoutPosition> positions = root.layoutPositions();
    AdaptAdvancement.LayoutPosition centre = positions.get(root);

    assertThat(positions.values()).doesNotHaveDuplicates();
    assertThat(positions.values()).allMatch(position -> position.x() >= 0F && position.y() >= 0F);
    for (AdaptAdvancement branch : branches) {
      AdaptAdvancement.LayoutPosition position = positions.get(branch);
      assertThat(Math.abs(position.x() - centre.x())).isLessThanOrEqualTo(3.5F);
      assertThat(Math.abs(position.y() - centre.y())).isLessThanOrEqualTo(1.5F);
      assertThat(Math.abs(position.x() - centre.x()) < 1F && Math.abs(position.y() - centre.y()) < 1F).isFalse();
    }
  }

  @Test
  @DisplayName("children sit in the cells next to their parent")
  void childrenSitNextToTheirParent() {
    AdaptAdvancement tierTwo = node("tier-two");
    AdaptAdvancement tierOne = node("tier-one", tierTwo);
    AdaptAdvancement other = node("other");
    AdaptAdvancement branch = node("branch", tierOne, other);
    AdaptAdvancement root = node("root", branch, node("sibling"));

    Map<AdaptAdvancement, AdaptAdvancement.LayoutPosition> positions = root.layoutPositions();

    assertThat(positions.values()).doesNotHaveDuplicates();
    assertThat(distance(positions.get(branch), positions.get(tierOne))).isLessThan(1.5F);
    assertThat(distance(positions.get(branch), positions.get(other))).isLessThan(1.5F);
    assertThat(distance(positions.get(tierOne), positions.get(tierTwo))).isLessThan(1.5F);
  }

  private static float distance(AdaptAdvancement.LayoutPosition first, AdaptAdvancement.LayoutPosition second) {
    return (float) Math.hypot(first.x() - second.x(), first.y() - second.y());
  }

  private AdaptAdvancement node(String key, AdaptAdvancement... children) {
    return AdaptAdvancement.builder()
        .key(key)
        .children(List.of(children))
        .build();
  }
}
