package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Taming, third ability: Pack Counter strikes back when a pet near you is hit. */
class PackCounterTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "taming", SkillTaming.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aPetHitSpendsAStackOnTheAttacker() {
    shield.ability(AbilitySlot.THIRD, 1, PackCounter.class);
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 3.5D, 0.5D);
    FakeLiving attacker = shield.zombie(4.5D, 0.5D);
    shield.stacks(2);
    Vec3 still = wolf.velocity();

    hit(wolf, attacker);

    assertThat(attacker.damageTaken()).isZero();
    shield.bench.advance((int) PackCounter.COUNTER_TICKS);
    assertThat(attacker.damageTaken()).isCloseTo(2.5D, within(0.001D));
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(1);
    assertThat(wolf.velocity()).isEqualTo(still);
  }

  @Test
  void theTopLevelGuardsPetsTenBlocksAway() {
    shield.ability(AbilitySlot.THIRD, 3, PackCounter.class);
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 9.5D, 0.5D);
    FakeLiving attacker = shield.zombie(10.5D, 0.5D);
    shield.stacks(1);

    hit(wolf, attacker);
    shield.bench.advance((int) PackCounter.COUNTER_TICKS);

    assertThat(attacker.damageTaken()).isCloseTo(2.5D, within(0.001D));
  }

  @Test
  void withoutStacksOrOutOfRangeNothingStrikesBack() {
    shield.ability(AbilitySlot.THIRD, 1, PackCounter.class);
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 3.5D, 0.5D);
    FakeLiving attacker = shield.zombie(4.5D, 0.5D);
    hit(wolf, attacker);
    shield.bench.advance((int) PackCounter.COUNTER_TICKS);
    assertThat(attacker.damageTaken()).isZero();

    shield.stacks(1);
    ShieldMob far = ShieldMob.pet(shield.bench.platform, shield.bench.player, 9.5D, 0.5D);
    hit(far, attacker);
    shield.bench.advance((int) PackCounter.COUNTER_TICKS);
    assertThat(attacker.damageTaken()).isZero();
  }

  private void hit(ShieldMob pet, FakeLiving attacker) {
    shield.bench.adapt.post(new EntityDamageByEntityEvent(pet, attacker, attacker, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        4D, false, FinalDamage.IDENTITY));
  }
}
