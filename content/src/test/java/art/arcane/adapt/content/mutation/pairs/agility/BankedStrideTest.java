package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Chronos, third ability: Banked Stride keeps a run's speed for the next sprint. */
class BankedStrideTest {
  private static final double BASE_ATTACK_SPEED = 4D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillChronos.class));
    bench.player.setAttributeBase(Attributes.ATTACK_SPEED, BASE_ATTACK_SPEED);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRunThatEndsIsBankedAndTheNextSprintStartsThere() {
    learn(1);
    AgilityParents.topSpeed(bench);
    double top = stream().bonus(bench.player);

    stopRunning();
    assertThat(stream().bonus(bench.player)).isZero();
    sprintStep();

    assertThat(top).isPositive();
    assertThat(stream().bonus(bench.player)).isCloseTo(top, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityTheNextSprintStartsFromNothing() {
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.topSpeed(bench);

    stopRunning();
    sprintStep();

    assertThat(stream().bonus(bench.player)).isLessThan(0.05D);
  }

  @Test
  void theBankRunsOutAfterThirtySecondsAtLevelOne() {
    learn(1);
    AgilityParents.topSpeed(bench);
    stopRunning();

    bench.advance(601);
    pulse();
    sprintStep();

    assertThat(stream().bonus(bench.player)).isLessThan(0.05D);
  }

  @Test
  void aHigherLevelKeepsTheBankLonger() {
    learn(3);
    AgilityParents.topSpeed(bench);
    double top = stream().bonus(bench.player);
    stopRunning();

    bench.advance(1_201);
    pulse();
    sprintStep();

    assertThat(stream().bonus(bench.player)).isCloseTo(top, within(1.0E-6D));
  }

  @Test
  void deathClearsTheBank() {
    learn(3);
    AgilityParents.topSpeed(bench);
    stopRunning();

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FIRE_TICK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    sprintStep();

    assertThat(stream().bonus(bench.player)).isLessThan(0.05D);
  }

  @Test
  void aWorldChangeOrCreativeClearsTheBank() {
    learn(3);
    AgilityParents.topSpeed(bench);
    stopRunning();
    bench.adapt.post(new PlayerChangedWorldEvent(bench.player, bench.world));
    sprintStep();
    assertThat(stream().bonus(bench.player)).isLessThan(0.05D);

    AgilityParents.topSpeed(bench);
    stopRunning();
    bench.adapt.post(new PlayerGameModeChangeEvent(bench.player, GameMode.CREATIVE));
    sprintStep();
    assertThat(stream().bonus(bench.player)).isLessThan(0.05D);
  }

  @Test
  void topSpeedQuickensAttacksAndTheBonusLingersThreeSeconds() {
    learn(1);
    AgilityParents.topSpeed(bench);

    pulse();
    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isCloseTo(BASE_ATTACK_SPEED * 1.2D, within(1.0E-6D));

    stopRunning();
    bench.advance(50);
    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isCloseTo(BASE_ATTACK_SPEED * 1.2D, within(1.0E-6D));
    bench.advance(15);
    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isCloseTo(BASE_ATTACK_SPEED, within(1.0E-6D));
  }

  @Test
  void aHigherLevelQuickensAttacksMore() {
    learn(3);
    AgilityParents.topSpeed(bench);

    pulse();

    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isCloseTo(BASE_ATTACK_SPEED * 1.4D, within(1.0E-6D));
  }

  @Test
  void belowTopSpeedAttacksAreUnchanged() {
    learn(3);

    pulse();

    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isCloseTo(BASE_ATTACK_SPEED, within(1.0E-6D));
  }

  private void stopRunning() {
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));
  }

  /** One sprinting step on the ground, which starts a new Slipstream run. */
  private void sprintStep() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    Loc from = bench.player.location();
    Loc to = from.add(0.3D, 0D, 0D);
    bench.player.setVelocity(new Vec3(0.3D, 0D, 0D));
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void pulse() {
    handler().onTick();
    bench.advance(1);
  }

  private Slipstream stream() {
    return AgilityMoves.slipstream();
  }

  private BankedStride handler() {
    return bench.handler("agility", "chronos", AbilitySlot.THIRD, BankedStride.class);
  }

  private void learn(int level) {
    bench.ability("agility", "chronos", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
