package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Architect, third ability: Scaffold Climber climbs scaffolding fast and builds it higher. */
class ScaffoldClimberTest {
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillArchitect.class));
    bench.world.set(0, SignatureBench.Y, 0, "scaffolding");
    bench.player.inventory().setItem(0, new FakeItem(SCAFFOLDING, 8));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void lookingUpClimbsFastAndToppingOutAddsAScaffold() {
    bench.ability("agility", "architect", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("agility", "architect", AbilitySlot.THIRD, ScaffoldClimber.class)).isNotNull();

    look(-60F);

    assertThat(bench.player.velocity().y()).isCloseTo(0.225D, within(1.0E-9D));
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 0).type()).isEqualTo(SCAFFOLDING);
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 2, 0).isAir()).isTrue();
  }

  @Test
  void theTopLevelAddsThreeScaffolds() {
    bench.ability("agility", "architect", AbilitySlot.THIRD, 3);

    look(-60F);

    assertThat(bench.world.blockAt(0, SignatureBench.Y + 3, 0).type()).isEqualTo(SCAFFOLDING);
    assertThat(bench.count(SCAFFOLDING)).isEqualTo(5);
  }

  @Test
  void lookingAheadLeavesTheClimbAlone() {
    bench.ability("agility", "architect", AbilitySlot.THIRD, 3);

    look(0F);

    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 0).isAir()).isTrue();
  }

  private void look(float pitch) {
    bench.player.moveTo(bench.player.location().withRotation(0F, pitch));
    AgilityParents.move(bench);
  }
}
