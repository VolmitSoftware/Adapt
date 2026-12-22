package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Axes, second ability: Bark Sprint builds absorption while sprinting with an axe. */
class BarkSprintTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachSecondOfSprintingWithAnAxeAddsOneBarkPoint() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));

    sprintSeconds(2);

    assertThat(bench.player.absorption()).isEqualTo(2D);
  }

  @Test
  void barkStopsAtTheLevelCap() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));

    sprintSeconds(9);

    assertThat(bench.player.absorption()).isEqualTo(4D);
  }

  @Test
  void theTopLevelBuildsToEight() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));

    sprintSeconds(12);

    assertThat(bench.player.absorption()).isEqualTo(8D);
  }

  @Test
  void noBarkWithoutAnAxe() {
    learn(3);

    sprintSeconds(3);

    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void noBarkWithoutSprinting() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));
    bench.player.setSprinting(false);
    bench.player.setOnGround(true);

    tick();
    tick();

    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void noBarkWhileSprintingThroughTheAir() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));
    bench.player.setSprinting(true);
    bench.player.setOnGround(false);

    tick();

    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void anAxeKillOfANaturalMobRestoresTwoBark() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));
    sprintSeconds(1);

    kill(AgilityMob.at(bench, "zombie", 2D, 2D));

    assertThat(bench.player.absorption()).isEqualTo(3D);
  }

  @Test
  void aKillRefillStopsAtTheCap() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    sprintSeconds(4);

    kill(AgilityMob.at(bench, "zombie", 2D, 2D));

    assertThat(bench.player.absorption()).isEqualTo(4D);
  }

  @Test
  void aSpawnerMobKillRestoresNothing() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));
    sprintSeconds(1);
    AgilityMob farmed = AgilityMob.at(bench, "zombie", 2D, 2D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    kill(farmed);

    assertThat(bench.player.absorption()).isEqualTo(1D);
  }

  @Test
  void knockbackResistanceHoldsOnlyWhileBarkDoes() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));

    double base = resist();
    sprintSeconds(1);
    assertThat(resist()).isCloseTo(base + 0.5D, within(1.0E-9D));

    bench.player.setAbsorption(0D);
    bench.player.setSprinting(false);
    tick();
    assertThat(resist()).isCloseTo(base, within(1.0E-9D));
  }

  @Test
  void puttingTheAxeAwayShedsTheBark() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    double base = resist();
    sprintSeconds(2);

    bench.player.holding(FakeItem.empty());
    tick();

    assertThat(bench.player.absorption()).isZero();
    assertThat(resist()).isCloseTo(base, within(1.0E-9D));
  }

  private double resist() {
    return AdaptAttributeService.get().value(bench.player, Attributes.KNOCKBACK_RESISTANCE);
  }

  private void sprintSeconds(int seconds) {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    for (int second = 0; second < seconds; second++) {
      tick();
    }
  }

  private void tick() {
    bench.handler("agility", "axes", AbilitySlot.SECOND, BarkSprint.class).onTick();
    bench.advance(1);
  }

  private void kill(AgilityMob victim) {
    victim.setDead(true);
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }

  private void learn(int level) {
    bench.ability("agility", "axes", AbilitySlot.SECOND, level);
  }
}
