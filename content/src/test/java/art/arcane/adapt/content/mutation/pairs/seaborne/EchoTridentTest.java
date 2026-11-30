package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Chronos, first ability: Echo Trident repeats a thrown hit a moment later. */
class EchoTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theEchoHitsForThirtyPercentAtTheFirstLevel() {
    sea.ability(AbilitySlot.FIRST, 1, EchoTrident.class);
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 10D);
    double before = zombie.health();
    sea.bench.advance(10);

    assertThat(before - zombie.health()).isEqualTo(3D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityNoEchoFollows() {
    sea.mutateOnly();
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 10D);
    double before = zombie.health();
    sea.bench.advance(10);

    assertThat(zombie.health()).isEqualTo(before);
  }
}
