package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Nether, third ability: Withering Parry withers the parried attacker and stops its healing. */
class WitheringParryTest {
  private static final Id WITHER = Id.minecraft("wither");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "nether", SkillNether.class, SkillSwords.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryGivesWitherTwoForThreeSecondsAtTheFirstLevelWithNoNetherite() {
    shield.ability(AbilitySlot.THIRD, 1, WitheringParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.effect(WITHER).amplifier()).isEqualTo(1);
    assertThat(attacker.effect(WITHER).durationTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelWithersForFiveSeconds() {
    shield.ability(AbilitySlot.THIRD, 3, WitheringParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.effect(WITHER).durationTicks()).isEqualTo(100);
  }

  @Test
  void theParriedAttackerCannotHealForTheSameTime() {
    shield.ability(AbilitySlot.THIRD, 1, WitheringParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(heal(attacker).isCancelled()).isTrue();
  }

  @Test
  void aPlayerAttackerGetsWitherOneAndHalfTheTime() {
    shield.ability(AbilitySlot.THIRD, 1, WitheringParry.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    shield.parry(rival);

    assertThat(rival.effect(WITHER).amplifier()).isZero();
    assertThat(rival.effect(WITHER).durationTicks()).isEqualTo(30);
    assertThat(heal(rival).isCancelled()).isTrue();
  }

  @Test
  void aBlockedHitOutsideTheParryWindowWithersNothing() throws InterruptedException {
    shield.ability(AbilitySlot.THIRD, 3, WitheringParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.unblocked(attacker, ShieldAbility.PARRY_WINDOW_MILLIS + 150L);

    assertThat(attacker.hasEffect(WITHER)).isFalse();
    assertThat(heal(attacker).isCancelled()).isFalse();
  }

  private EntityRegainHealthEvent heal(EntityRef who) {
    return shield.bench.adapt.post(new EntityRegainHealthEvent(who, 2D, EntityRegainHealthEvent.Reason.REGEN));
  }
}
