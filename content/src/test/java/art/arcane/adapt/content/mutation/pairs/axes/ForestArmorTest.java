package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Discovery, third ability: Forest Armor turns nearby trees into armor. */
class ForestArmorTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThickForestGivesArmor() {
    axes.bench.ability("axes", "discovery", AbilitySlot.THIRD, 1);
    forest();

    move();

    assertThat(axes.bench.player.modifiers(Attributes.ARMOR)).isNotEmpty();
    assertThat(axes.bench.handler("axes", "discovery", AbilitySlot.THIRD, ForestArmor.class)
        .trees(axes.bench.player.location())).isGreaterThan(8);
  }

  @Test
  void openGroundGivesNone() {
    axes.bench.ability("axes", "discovery", AbilitySlot.THIRD, 3);

    move();

    assertThat(axes.bench.player.modifiers(Attributes.ARMOR)).isEmpty();
  }

  @Test
  void withoutTheAbilityTheForestGivesNone() {
    axes.bench.kit.mutate("axes", "discovery");
    forest();

    move();

    assertThat(axes.bench.player.modifiers(Attributes.ARMOR)).isEmpty();
  }

  private void forest() {
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        if (Math.abs(x) + Math.abs(z) > 1) {
          for (int y = 60; y <= 67; y++) {
            axes.bench.world.set(x, y, z, (x + z) % 2 == 0 ? "oak_log" : "oak_leaves");
          }
        }
      }
    }
  }

  private void move() {
    Loc at = axes.bench.player.location();
    axes.bench.adapt.post(new PlayerMoveEvent(axes.bench.player, at, at));
  }
}
