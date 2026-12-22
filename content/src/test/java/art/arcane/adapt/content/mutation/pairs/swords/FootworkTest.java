package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Agility, second ability: Footwork keeps the run through sprinting sword hits and plates you. */
class FootworkTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DuelMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillAgility.class));
    zombie = DuelMob.monster(bench.world, 0.5D, 2.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintingSwordHitAddsTwoPlatingAtTheFirstLevel() {
    learn(1);
    assertThat(bench.handler("swords", "agility", AbilitySlot.SECOND, Footwork.class)).isNotNull();
    double before = armor();

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(armor() - before).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void theTopLevelAddsFourPlating() {
    learn(3);
    double before = armor();

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(armor() - before).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void platingStopsAtTheCapPlusTheLevelBonus() {
    learn(1);
    double before = armor();
    for (int hit = 0; hit < 40; hit++) {
      bench.player.setSprinting(true);
      bench.kit.hit(bench.player, zombie, 1D, false);
    }
    double capped = armor();
    bench.player.setSprinting(true);
    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(armor()).isEqualTo(capped);
    assertThat(capped - before).isGreaterThan(2D);
  }

  @Test
  void aHitWhileWalkingAddsNothing() {
    learn(3);
    bench.player.setSprinting(false);
    double before = armor();

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(armor()).isEqualTo(before);
  }

  @Test
  void aBlockedHitAddsNothing() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.setBlocking(true);
    double before = armor();

    bench.kit.hit(bench.player, rival, 4D, false);

    assertThat(armor()).isEqualTo(before);
  }

  @Test
  void aVanillaClientKeepsItsSprintAndRunSpeedTheTickAfterTheHit() {
    learn(1);
    bench.player.setMovement(new Vec3(0.4D, 0D, 0.1D));

    bench.kit.hit(bench.player, zombie, 4D, false);
    bench.player.setSprinting(false);
    bench.player.setVelocity(new Vec3(0.24D, 0D, 0.06D));
    bench.advance(1);

    assertThat(bench.player.isSprinting()).isTrue();
    assertThat(bench.player.velocity().x()).isCloseTo(0.4D, within(0.04D));
    assertThat(bench.player.velocity().z()).isCloseTo(0.1D, within(0.01D));
  }

  @Test
  void theTopLevelDoublesTheRunningHitsKnockback() {
    learn(3);
    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(knockback().x()).isCloseTo(0.8D, within(1.0E-9D));
    assertThat(knockback().y()).isCloseTo(0.1D, within(1.0E-9D));
  }

  @Test
  void lowerLevelsKeepTheKnockback() {
    learn(2);
    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(knockback().x()).isCloseTo(0.4D, within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityARunningHitAddsNothing() {
    bench.kit.mutate("swords", "agility");
    learnAgility(AgilityArmorUp.class);
    double before = armor();

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(armor()).isEqualTo(before);
  }

  private Vec3 knockback() {
    EntityKnockbackEvent e = new EntityKnockbackEvent(zombie, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.4D, 0.1D, 0D));
    e.setSources(bench.player, bench.player);
    return bench.adapt.post(e).knockback();
  }

  private void learn(int level) {
    bench.ability("swords", "agility", AbilitySlot.SECOND, level);
    learnAgility(AgilityArmorUp.class);
  }

  private <A extends Adaptation<?>> A learnAgility(Class<A> type) {
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("agility"))) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine("agility").setAdaptation(adaptation, adaptation.getMaxLevel());
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName() + " in agility");
  }

  private double armor() {
    return bench.player.attributeValue(Attributes.ARMOR);
  }
}
