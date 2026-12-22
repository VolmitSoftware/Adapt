package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A block another ability stopped, credited to the owner's Blocking abilities as a shield block. */
class ShieldAbilityHooksTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "unarmed", SkillUnarmed.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void creditBlockGivesOneCounterStackPerHit() {
    shield.ability(AbilitySlot.THIRD, 1, PressureCounter.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    EntityDamageByEntityEvent first = shield.struck(zombie, 4D);
    EntityDamageByEntityEvent second = shield.struck(zombie, 4D);
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();

    ShieldAbility.creditBlock(shield.bench.player, zombie, first);
    ShieldAbility.creditBlock(shield.bench.player, zombie, first);
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(1);

    ShieldAbility.creditBlock(shield.bench.player, zombie, second);
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(2);
  }

  @Test
  void creditBlockDoesNothingForSomeoneWithoutABlockingAbility() {
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    ShieldAbility.creditBlock(shield.bench.player, zombie, shield.struck(zombie, 4D));

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();
  }

  @Test
  void blockedFromArcWearsTheShieldSoundsOnceAndStacksOncePerHit() {
    PressureCounter counter = shield.ability(AbilitySlot.THIRD, 1, PressureCounter.class);
    shield.shield();
    FakeLiving zombie = shield.zombie(0.5D, -2.5D);
    EntityDamageByEntityEvent hit = shield.struck(zombie, 4D);

    ShieldAbility.Guard.blockedFromArc(counter, shield.bench.player, hit);
    ShieldAbility.Guard.blockedFromArc(counter, shield.bench.player, hit);
    shield.bench.advance(1);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(1);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(4);
    assertThat(shield.bench.player.heardSounds()).filteredOn((Id sound) -> sound.equals(Sounds.ITEM_SHIELD_BLOCK)).hasSize(1);
  }

  @Test
  void blockedFromArcDoesNothingOnTheShieldsLastPoint() {
    PressureCounter counter = shield.ability(AbilitySlot.THIRD, 1, PressureCounter.class);
    FakeItem worn = FakeItem.tool("shield", 336);
    worn.setDamage(335);
    shield.bench.player.inventory().setOffHand(worn);
    FakeLiving zombie = shield.zombie(0.5D, -2.5D);

    ShieldAbility.Guard.blockedFromArc(counter, shield.bench.player, shield.struck(zombie, 4D));
    shield.bench.advance(1);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();
    assertThat(shield.bench.player.heardSounds()).doesNotContain(Sounds.ITEM_SHIELD_BLOCK);
  }
}
