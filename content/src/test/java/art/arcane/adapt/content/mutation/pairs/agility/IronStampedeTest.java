package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Golemancy, third ability: Iron Stampede runs your following golems beside you and strikes what they pass. */
class IronStampedeTest {
  private static final double RUN_SPEED = 0.2D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillGolemancy.class));
    bench.player.setAttributeBase(Attributes.MOVEMENT_SPEED, RUN_SPEED);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void followingGolemsMatchYourRunSpeed() {
    learn(1);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN);

      sprintPulse();

      assertThat(golem.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(RUN_SPEED * 43.17D / 20D, within(1.0E-6D));
    }
  }

  @Test
  void aGolemStrikesAPassingHostileOncePerThreeSeconds() {
    learn(1);
    AgilityMob zombie = brute(5.5D, 0.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN);

      sprintPulse();
      assertThat(zombie.damageTaken()).isCloseTo(18D, within(1.0E-6D));
      assertThat(zombie.velocity().y()).isPositive();
      bench.advance(30);
      sprintPulse();
      assertThat(zombie.damageTaken()).isCloseTo(18D, within(1.0E-6D));
      bench.advance(40);
      sprintPulse();
      assertThat(zombie.damageTaken()).isCloseTo(36D, within(1.0E-6D));
    }
  }

  @Test
  void aHigherLevelStrikesHarderAndRunsMoreGolems() {
    learn(3);
    AgilityMob zombie = brute(5.5D, 0.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN);

      sprintPulse();

      assertThat(zombie.damageTaken()).isCloseTo(22.5D, within(1.0E-6D));
    }
    bench.close();
    start();
    learn(1);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      List<AgilityMob> line = new java.util.ArrayList<>();
      for (int i = 0; i < 5; i++) {
        line.add(golems.golem(2.5D + i, 0.5D, GolemCoreType.GUARDIAN));
      }

      sprintPulse();

      long running = line.stream().filter((AgilityMob g) -> g.attributeValue(Attributes.MOVEMENT_SPEED) > 0.25D + 1.0E-6D).count();
      assertThat(running).isEqualTo(4L);
    }
  }

  @Test
  void passiveMobsAndOtherGolemsAreNeverStruck() {
    learn(1);
    AgilityMob cow = AgilityMob.at(bench, "cow", 5.5D, 0.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityMob other = golems.stranger(5.5D, 1.5D);

      sprintPulse();

      assertThat(cow.damageTaken()).isZero();
      assertThat(other.damageTaken()).isZero();
    }
  }

  @Test
  void theChargeEndsTwoSecondsAfterYouStopSprinting() {
    learn(1);
    AgilityMob zombie = brute(5.5D, 0.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN);
      sprintPulse();
      bench.player.setSprinting(false);
      bench.advance(61);
      pulse();
      double taken = zombie.damageTaken();

      bench.advance(1);
      pulse();

      assertThat(zombie.damageTaken()).isCloseTo(taken, within(1.0E-6D));
      assertThat(golem.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.25D, within(1.0E-6D));
    }
  }

  @Test
  void golemsThatAreNotFollowingStayOutAndEscortsTakeNoFallDamage() {
    learn(1);
    AgilityMob zombie = brute(5.5D, 0.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob guard = golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN, GolemMode.STAY);
      AgilityMob escort = golems.golem(3.5D, 1.5D, GolemCoreType.GUARDIAN);

      sprintPulse();

      assertThat(guard.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.25D, within(1.0E-6D));
      assertThat(fall(escort).isCancelled()).isTrue();
      assertThat(fall(guard).isCancelled()).isFalse();
      assertThat(zombie.damageTaken()).isPositive();
    }
  }

  private EntityDamageEvent fall(AgilityMob golem) {
    return bench.adapt.post(new EntityDamageEvent(golem, DamageCause.FALL, Id.minecraft("fall"), 8D, FinalDamage.IDENTITY));
  }

  private AgilityMob brute(double x, double z) {
    AgilityMob mob = AgilityMob.at(bench, "zombie", x, z);
    mob.trait(EntityTrait.MONSTER);
    return mob;
  }

  private void sprintPulse() {
    bench.player.setSprinting(true);
    pulse();
  }

  private void pulse() {
    handler().onTick();
    bench.advance(1);
  }

  private IronStampede handler() {
    return bench.handler("agility", "golemancy", AbilitySlot.THIRD, IronStampede.class);
  }

  private void learn(int level) {
    bench.ability("agility", "golemancy", AbilitySlot.THIRD, level);
  }
}
