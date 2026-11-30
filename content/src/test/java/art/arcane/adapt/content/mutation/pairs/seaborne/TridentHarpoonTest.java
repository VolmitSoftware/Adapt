package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Hunter, first ability: Trident Harpoon drags hooked creatures toward you. */
class TridentHarpoonTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theHookedMobIsDraggedTowardYou() {
    sea.ability(AbilitySlot.FIRST, 1, TridentHarpoon.class);
    FakeLiving zombie = sea.zombie(8D);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(8);

    assertThat(zombie.velocity().x()).isNegative();
  }

  @Test
  void aMobHookedInWaterIsMarked() {
    sea.ability(AbilitySlot.FIRST, 1, TridentHarpoon.class);
    FakeLiving zombie = sea.zombie(8D);
    zombie.setInWater(true);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(1);

    assertThat(zombie.hasEffect(Id.minecraft("glowing"))).isTrue();
  }

  @Test
  void withoutTheAbilityTheMobStays() {
    sea.mutateOnly();
    FakeLiving zombie = sea.zombie(8D);

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(8);

    assertThat(zombie.velocity().lengthSquared()).isZero();
  }
}
