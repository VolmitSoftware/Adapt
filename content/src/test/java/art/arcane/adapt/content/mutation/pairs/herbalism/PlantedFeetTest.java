package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Unarmed, third ability: Planted Feet weakens knockback on soil. */
class PlantedFeetTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillUnarmed.class));
    ground("moss_block");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void knockbackOnMossIsThirtyPercentWeakerAtTheFirstLevel() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("herbalism", "unarmed", AbilitySlot.THIRD, PlantedFeet.class)).isNotNull();

    assertThat(knock().x()).isCloseTo(0.7D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelTakesSeventyPercent() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 3);

    assertThat(knock().x()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void stoneKeepsTheWholeKnockback() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 3);
    ground("stone");

    assertThat(knock().x()).isEqualTo(1D);
  }

  private void ground(String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(type));
  }

  private Vec3 knock() {
    return bench.adapt.post(new EntityKnockbackEvent(bench.player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D))).knockback();
  }
}
