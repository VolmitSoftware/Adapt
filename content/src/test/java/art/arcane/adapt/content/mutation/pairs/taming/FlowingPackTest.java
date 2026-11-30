package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.skill.SkillSwords;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Swords, second ability: your Blade Flow strengthens pet bites. */
class FlowingPackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillSwords.class, "swords", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void yourFlowStacksMakeBitesHitHarder() {
    pets.learn(1);
    TempestFlow tempest = pets.upgrade("swords", TempestFlow.class, 1);
    tempest.flow.build(pets.player, 5, 5_000L, System.currentTimeMillis());
    tempest.flow.build(pets.player, 5, 5_000L, System.currentTimeMillis());

    assertThat(pets.bite(pets.wolf(1.5D, 0.5D), pets.enemy("zombie", 2.5D, 0.5D), 10D).damage()).isCloseTo(10.6D, within(1.0E-9D));
  }

  @Test
  void withoutStacksBitesStayPlain() {
    pets.learn(3);
    pets.upgrade("swords", TempestFlow.class, 1);

    assertThat(pets.bite(pets.wolf(1.5D, 0.5D), pets.enemy("zombie", 2.5D, 0.5D), 10D).damage()).isEqualTo(10D);
  }
}
