package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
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
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Swords, first ability: Parry Cut answers a sword-hand parry with an instant cut. */
class ParryCutTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "swords", SkillSwords.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryWithASwordCutsTheAttackerForAFullSwordHit() {
    shield.ability(AbilitySlot.FIRST, 1, ParryCut.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    shield.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isCloseTo(10D, within(0.001D));
    assertThat(attacker.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }

  @Test
  void theTopLevelCutsForACriticalHitAndHamstrings() {
    shield.ability(AbilitySlot.FIRST, 3, ParryCut.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    shield.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isCloseTo(15D, within(0.001D));
    assertThat(attacker.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(1D);
  }

  @Test
  void aHitBeforeTheShieldStartsBlockingIsStillAParryAndIsNegated() throws InterruptedException {
    shield.ability(AbilitySlot.FIRST, 3, ParryCut.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    shield.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    EntityDamageByEntityEvent hit = shield.unblocked(attacker, 200L);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(attacker.damageTaken()).isCloseTo(15D, within(0.001D));
  }

  @Test
  void aHitPastTheParryWindowIsNoParry() throws InterruptedException {
    shield.ability(AbilitySlot.FIRST, 3, ParryCut.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    EntityDamageByEntityEvent hit = shield.unblocked(attacker, ShieldAbility.PARRY_WINDOW_MILLIS + 100L);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void aRaiseWhileTheShieldCoolsDownOpensNoParry() {
    shield.ability(AbilitySlot.FIRST, 3, ParryCut.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    shield.bench.player.setCooldown(Id.minecraft("shield"), 100);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void aParryWithoutASwordOrALateBlockDoesNotCut() {
    shield.ability(AbilitySlot.FIRST, 3, ParryCut.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);

    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    shield.blocked(attacker, 4D);

    assertThat(attacker.damageTaken()).isZero();
  }
}
