package art.arcane.adapt.content.golem.reveal;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class NodeFocusTest {
  private static final Vec3 EYE = new Vec3(0D, 1.6D, 0D);
  private static final Vec3 NORTH = new Vec3(0D, 0D, -1D);

  @Test
  void theNodeInTheViewLineGetsTheLabelOverANearerOne() {
    Map<String, Vec3> labels = new LinkedHashMap<>();
    labels.put("near", new Vec3(1.5D, 1.6D, 0D));
    labels.put("looked", new Vec3(0D, 1.6D, -5D));

    assertThat(NodeFocus.pick(EYE, NORTH, labels, null)).isEqualTo("looked");
  }

  @Test
  void withNothingInTheViewLineTheNearestNodeGetsTheLabel() {
    Map<String, Vec3> labels = new LinkedHashMap<>();
    labels.put("far", new Vec3(4D, 1.6D, 4D));
    labels.put("near", new Vec3(-2D, 1.6D, 0D));

    assertThat(NodeFocus.pick(EYE, NORTH, labels, null)).isEqualTo("near");
  }

  @Test
  void aCloseRivalDoesNotTakeTheLabelFromTheNodeThatHasIt() {
    Map<String, Vec3> labels = new LinkedHashMap<>();
    labels.put("held", new Vec3(0.02D, 1.6D, -5D));
    labels.put("rival", new Vec3(0D, 1.6D, -5D));

    assertThat(NodeFocus.pick(EYE, NORTH, labels, "held")).isEqualTo("held");
    assertThat(NodeFocus.pick(EYE, NORTH, labels, null)).isEqualTo("rival");
  }

  @Test
  void aClearlyNearerNodeTakesTheLabelWhenNothingIsLookedAt() {
    Map<String, Vec3> labels = new LinkedHashMap<>();
    labels.put("held", new Vec3(4D, 1.6D, 0D));
    labels.put("nearer", new Vec3(-1D, 1.6D, 0D));

    assertThat(NodeFocus.pick(EYE, NORTH, labels, "held")).isEqualTo("nearer");
  }

  @Test
  void noShownNodesMeansNoLabel() {
    assertThat(NodeFocus.pick(EYE, NORTH, Map.<String, Vec3>of(), "gone")).isNull();
  }
}
