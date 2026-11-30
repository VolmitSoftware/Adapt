package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Swords, third ability: Bleeding Trident makes thrown hits bleed. */
class BleedingTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillSwords.class, "swords");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrownHitBleedsTheTarget() {
    sea.ability(AbilitySlot.THIRD, 1, BleedingTrident.class);
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(20);

    assertThat(zombie.health()).isLessThan(20D);
  }

  @Test
  void withoutTheAbilityNothingBleeds() {
    sea.mutateOnly();
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(20);

    assertThat(zombie.health()).isEqualTo(20D);
  }
}
