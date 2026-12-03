package art.arcane.adapt.engine.advancement;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptAdvancementLayoutTest {

  @Test
  @DisplayName("branches wrap into rows instead of one column")
  void branchesWrapIntoRows() {
    AdaptAdvancement firstLeaf = node("first-leaf");
    AdaptAdvancement firstMiddle = node("first-middle", firstLeaf);
    AdaptAdvancement first = node("first", firstMiddle);
    AdaptAdvancement secondLeaf = node("second-leaf");
    AdaptAdvancement second = node("second", secondLeaf);
    AdaptAdvancement thirdLeaf = node("third-leaf");
    AdaptAdvancement third = node("third", thirdLeaf);
    AdaptAdvancement fourthLeaf = node("fourth-leaf");
    AdaptAdvancement fourth = node("fourth", fourthLeaf);
    AdaptAdvancement root = node("root", first, second, third, fourth);

    Map<AdaptAdvancement, AdaptAdvancement.LayoutPosition> positions = root.layoutPositions();

    assertThat(positions.get(first)).isEqualTo(new AdaptAdvancement.LayoutPosition(2F, 1F));
    assertThat(positions.get(firstMiddle)).isEqualTo(new AdaptAdvancement.LayoutPosition(3F, 1F));
    assertThat(positions.get(firstLeaf)).isEqualTo(new AdaptAdvancement.LayoutPosition(4F, 1F));
    assertThat(positions.get(second)).isEqualTo(new AdaptAdvancement.LayoutPosition(2F, 2F));
    assertThat(positions.get(third)).isEqualTo(new AdaptAdvancement.LayoutPosition(4F, 2F));
    assertThat(positions.get(thirdLeaf)).isEqualTo(new AdaptAdvancement.LayoutPosition(5F, 2F));
    assertThat(positions.get(fourth)).isEqualTo(new AdaptAdvancement.LayoutPosition(2F, 3F));
    assertThat(positions.get(root)).isEqualTo(new AdaptAdvancement.LayoutPosition(1F, 2F));
  }

  @Test
  @DisplayName("a skill's worth of branches comes out wider than tall")
  void manyBranchesFillTheWindow() {
    List<AdaptAdvancement> branches = new ArrayList<>();
    for (int index = 0; index < 12; index++) {
      branches.add(node("branch-" + index, node("leaf-" + index)));
    }
    AdaptAdvancement root = node("root", branches.toArray(new AdaptAdvancement[0]));

    Map<AdaptAdvancement, AdaptAdvancement.LayoutPosition> positions = root.layoutPositions();

    assertThat(positions.values()).extracting(AdaptAdvancement.LayoutPosition::x).contains(1F, 7F).allMatch(x -> x <= 7F);
    assertThat(positions.values()).extracting(AdaptAdvancement.LayoutPosition::y).contains(1F, 4F).allMatch(y -> y <= 4F);
    assertThat(positions.values()).doesNotHaveDuplicates();
    assertThat(positions.get(root)).isEqualTo(new AdaptAdvancement.LayoutPosition(1F, 2.5F));
  }

  @Test
  @DisplayName("branch parents are centered over their children")
  void branchParentsAreCentered() {
    AdaptAdvancement upper = node("upper");
    AdaptAdvancement upperMiddle = node("upper-middle");
    AdaptAdvancement lowerMiddle = node("lower-middle");
    AdaptAdvancement lower = node("lower");
    AdaptAdvancement branch = node("branch", upper, upperMiddle, lowerMiddle, lower);
    AdaptAdvancement root = node("root", branch);

    Map<AdaptAdvancement, AdaptAdvancement.LayoutPosition> positions = root.layoutPositions();

    assertThat(positions.get(upper).y()).isEqualTo(1F);
    assertThat(positions.get(lower).y()).isEqualTo(4F);
    assertThat(positions.get(branch).y()).isEqualTo(2.5F);
    assertThat(positions.get(root).y()).isEqualTo(2.5F);
  }

  private AdaptAdvancement node(String key, AdaptAdvancement... children) {
    return AdaptAdvancement.builder()
        .key(key)
        .children(List.of(children))
        .build();
  }
}
