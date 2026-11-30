package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Agility, third ability: Escape Hour grants speed and armor on a save. */
class EscapeHourTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveGrantsSprintArmorAndSpeed() {
    bench.ability("chronos", "agility", AbilitySlot.THIRD, 1);
    GuardBench.learnGuard(bench);
    double armor = bench.player.attributeValue(Attributes.ARMOR);
    double speed = bench.player.attributeValue(Attributes.MOVEMENT_SPEED);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isGreaterThan(armor);
    assertThat(bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThan(speed);
  }

  @Test
  void withoutASaveNothingChanges() {
    bench.ability("chronos", "agility", AbilitySlot.THIRD, 3);
    double armor = bench.player.attributeValue(Attributes.ARMOR);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(armor);
  }
}
