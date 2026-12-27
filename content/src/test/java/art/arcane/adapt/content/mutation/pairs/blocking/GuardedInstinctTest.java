package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeViewers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Hunter, first ability: Guarded Instinct fires the Hunter struck boons on blocked hits. */
class GuardedInstinctTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedHitFiresBloodFrenzyAndMarksTheAttacker() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedInstinct.class);
    BloodFrenzy frenzy = shield.bench.upgrade("hunter", BloodFrenzy.class, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    credit(attacker, 10D);

    BloodFrenzy.Grant grant = frenzy.lastGrant(shield.bench.player);
    assertThat(grant).isNotNull();
    assertThat(grant.cause()).isEqualTo(BloodFrenzy.Cause.ABILITY);
    assertThat(shield.bench.glows(attacker)).isTrue();
  }

  @Test
  void theAttackerGlowsForTheDefenderAlone() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedInstinct.class);
    FakePlayer bystander = shield.bench.platform.player("Bystander", 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    credit(attacker, 10D);

    assertThat(attacker.hasEffect(Id.minecraft("glowing"))).isFalse();
    assertThat(shield.bench.glows(attacker)).isTrue();
    assertThat(((FakeViewers) shield.bench.platform.platform().viewers()).glows(bystander, attacker)).isFalse();
  }

  @Test
  void aPlainBlockSetsOffNoFrenzyOfItsOwn() {
    BloodFrenzy frenzy = shield.bench.upgrade("hunter", BloodFrenzy.class, 1);

    shield.blocked(shield.zombie(0.5D, 2.5D), 10D);

    assertThat(frenzy.lastGrant(shield.bench.player)).isNull();
  }

  @Test
  void theTopLevelCountsMoreOfTheHit() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedInstinct.class);
    BloodFrenzy first = shield.bench.upgrade("hunter", BloodFrenzy.class, 1);
    credit(shield.zombie(0.5D, 2.5D), 10D);
    double low = first.lastGrant(shield.bench.player).scale();
    shield.close();

    shield = new ShieldBench(data, "hunter", SkillHunter.class);
    shield.ability(AbilitySlot.FIRST, 3, GuardedInstinct.class);
    BloodFrenzy second = shield.bench.upgrade("hunter", BloodFrenzy.class, 1);
    credit(shield.zombie(0.5D, 2.5D), 10D);
    double high = second.lastGrant(shield.bench.player).scale();

    assertThat(high).isGreaterThan(low);
  }

  @Test
  void aSecondBlockInsideTheGateFiresNothingNew() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedInstinct.class);
    BloodFrenzy frenzy = shield.bench.upgrade("hunter", BloodFrenzy.class, 1);
    credit(shield.zombie(0.5D, 2.5D), 10D);
    BloodFrenzy.Grant before = frenzy.lastGrant(shield.bench.player);

    FakeLiving second = shield.zombie(1.5D, 2.5D);
    credit(second, 10D);

    assertThat(frenzy.lastGrant(shield.bench.player)).isSameAs(before);
    assertThat(shield.bench.glows(second)).isFalse();
  }

  @Test
  void aFarmedAttackerFiresNothing() {
    shield.ability(AbilitySlot.FIRST, 3, GuardedInstinct.class);
    BloodFrenzy frenzy = shield.bench.upgrade("hunter", BloodFrenzy.class, 1);
    FakeLiving farmed = shield.zombie(0.5D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    credit(farmed, 10D);

    assertThat(frenzy.lastGrant(shield.bench.player)).isNull();
    assertThat(shield.bench.glows(farmed)).isFalse();
  }

  @Test
  void anUnblockedHitFiresNothing() {
    shield.ability(AbilitySlot.FIRST, 3, GuardedInstinct.class);
    BloodFrenzy frenzy = shield.bench.upgrade("hunter", BloodFrenzy.class, 1);

    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.struck(attacker, 10D);

    BloodFrenzy.Grant grant = frenzy.lastGrant(shield.bench.player);
    assertThat(grant == null || grant.cause() != BloodFrenzy.Cause.ABILITY).isTrue();
    assertThat(shield.bench.glows(attacker)).isFalse();
  }

  /** A hit the shield blocked, credited to the ability without the Hunter's own struck handler seeing a damage event. */
  private void credit(FakeLiving attacker, double damage) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(shield.bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, base -> base);
    ShieldAbility.creditBlock(shield.bench.player, attacker, hit);
  }
}
