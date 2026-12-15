package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Excavation, third ability: Spade Haft digs soil with an axe at a shovel's pace. */
class SpadeHaftTest {
  private static final Id HASTE = Id.minecraft("haste");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillExcavation.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void diggingDirtGivesHalfAnIronShovelsSpeed() {
    axes.bench.ability("axes", "excavation", AbilitySlot.THIRD, 1);

    dig("dirt");

    assertThat(axes.bench.player.effect(HASTE).amplifier()).isEqualTo(9);
    assertThat(axes.bench.platform.fx().particles()).anySatisfy(particle -> {
      assertThat(particle.viewer()).isEqualTo(axes.bench.player);
      assertThat(particle.spec().type()).isEqualTo(Particles.DUST_COLOR_TRANSITION.type());
      assertThat(particle.count()).isEqualTo(4);
    });
  }

  @Test
  void theTopLevelDigsAtFullShovelSpeed() {
    axes.bench.ability("axes", "excavation", AbilitySlot.THIRD, 3);

    dig("grass_block");

    assertThat(axes.bench.player.effect(HASTE).amplifier()).isEqualTo(24);
  }

  @Test
  void stoneGetsNoHaste() {
    axes.bench.ability("axes", "excavation", AbilitySlot.THIRD, 3);

    dig("stone");

    assertThat(axes.bench.player.hasEffect(HASTE)).isFalse();
  }

  private void dig(String block) {
    axes.bench.world.set(1, 61, 0, block);
    axes.bench.adapt.post(new BlockDamageEvent(axes.bench.player, axes.bench.world.blockAt(1, 61, 0),
        axes.bench.player.inventory().mainHand(), false));
  }
}
