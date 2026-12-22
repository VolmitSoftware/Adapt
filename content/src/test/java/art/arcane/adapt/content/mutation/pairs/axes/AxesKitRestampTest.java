package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Rewriting the axe a thrown axe's recovery stamp hands back. */
class AxesKitRestampTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aStampedThrowHandsBackTheRewrittenAxe() {
    ProjectileRef ball = axes.stamped(4D);
    FakeItem rewritten = FakeItem.tool("golden_axe", 32);

    assertThat(AxesKit.restamp(axes.bench.player, ball.uuid(), rewritten)).isTrue();

    ItemRef carried = AxesKit.carriedAxe(axes.bench.player, ball.uuid());
    assertThat(carried).isNotNull();
    assertThat(carried.type()).isEqualTo(Id.minecraft("golden_axe"));
  }

  @Test
  void aThrowWithoutAStampIsLeftUnstamped() {
    UUID unknown = UUID.randomUUID();

    assertThat(AxesKit.restamp(axes.bench.player, unknown, FakeItem.tool("iron_axe", 250))).isFalse();
    assertThat(AxesKit.stamped(axes.bench.player, unknown)).isFalse();
  }
}
