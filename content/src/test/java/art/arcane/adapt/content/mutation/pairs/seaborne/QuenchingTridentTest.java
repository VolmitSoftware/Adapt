package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Nether, first ability: Quenching Trident puts out burning targets for extra damage. */
class QuenchingTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillNether.class, "nether");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aBurningTargetIsQuenchedForExtraDamageAndBlindsMonstersNearby() {
    sea.ability(AbilitySlot.FIRST, 1, QuenchingTrident.class);
    FakeLiving zombie = sea.zombie(3D);
    FakeLiving neighbour = sea.zombie(4D);
    zombie.setFireTicks(100);

    EntityDamageByEntityEvent hit = sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.advance(1);

    assertThat(hit.damage()).isEqualTo(6D);
    assertThat(zombie.fireTicks()).isZero();
    assertThat(neighbour.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void oneTargetIsQuenchedOnlyOnceInAWhile() {
    sea.ability(AbilitySlot.FIRST, 3, QuenchingTrident.class);
    FakeLiving zombie = sea.zombie(3D);
    zombie.setFireTicks(100);
    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    zombie.setFireTicks(100);

    assertThat(sea.tridentHit(sea.throwTrident(), zombie, 4D).damage()).isEqualTo(4D);
  }

  @Test
  void aTargetThatIsNotBurningTakesTheHitAsItIs() {
    sea.ability(AbilitySlot.FIRST, 3, QuenchingTrident.class);

    assertThat(sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 4D).damage()).isEqualTo(4D);
  }
}
