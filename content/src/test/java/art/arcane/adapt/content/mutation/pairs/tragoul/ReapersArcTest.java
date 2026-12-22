package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Axes, third ability: Reaper's Arc executes the wounded in an axe swing's arc. */
class ReapersArcTest {
  private static final double SWING = 4D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ReapersArc reaper;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAxes.class));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("tragoul", "axes", AbilitySlot.THIRD, level);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    reaper = bench.handler("tragoul", "axes", AbilitySlot.THIRD, ReapersArc.class);
  }

  private OverflowHealMob mob(Id type, double max, double health, double x, double z) {
    OverflowHealMob mob = OverflowHealMob.animal(bench.platform, type, x, z);
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, max);
    mob.setHealth(health);
    return mob;
  }

  private OverflowHealMob zombie(double health, double x, double z) {
    return mob(Id.minecraft("zombie"), 20D, health, x, z);
  }

  private void swing(OverflowHealMob primary) {
    bench.kit.hit(bench.player, primary, SWING, false);
    bench.advance(3);
  }

  @Test
  void aWoundedMobInTheArcDiesAndAHealthyOneDoesNot() {
    learn(1);
    OverflowHealMob primary = zombie(20D, 0.5D, 2.5D);
    OverflowHealMob wounded = zombie(3D, 1.5D, 2.5D);
    OverflowHealMob healthy = zombie(15D, -0.5D, 2.5D);

    swing(primary);

    assertThat(wounded.health()).isZero();
    assertThat(healthy.health()).isGreaterThan(0D);
    assertThat(primary.health()).isGreaterThan(0D);
  }

  @Test
  void aWoundedPrimaryTargetIsExecutedToo() {
    learn(1);
    OverflowHealMob primary = zombie(3D, 0.5D, 2.5D);

    swing(primary);

    assertThat(primary.health()).isZero();
  }

  @Test
  void aQuarterOfHealthSurvivesTheFirstLevel() {
    learn(1);
    OverflowHealMob mob = zombie(5D, 0.5D, 2.5D);

    swing(mob);

    assertThat(mob.health()).isGreaterThan(0D);
  }

  @Test
  void aQuarterOfHealthDiesAtTheSecondLevel() {
    learn(2);
    OverflowHealMob mob = zombie(5D, 0.5D, 2.5D);

    swing(mob);

    assertThat(mob.health()).isZero();
  }

  @Test
  void aThirdOfHealthSurvivesTheSecondLevel() {
    learn(2);
    OverflowHealMob mob = zombie(6.5D, 0.5D, 2.5D);

    swing(mob);

    assertThat(mob.health()).isGreaterThan(0D);
  }

  @Test
  void aThirdOfHealthDiesAtTheThirdLevel() {
    learn(3);
    OverflowHealMob mob = zombie(6D, 0.5D, 2.5D);

    swing(mob);

    assertThat(mob.health()).isZero();
  }

  @Test
  void aBigMobTakesTheBonusInsteadOfTheExecution() {
    learn(1);
    OverflowHealMob ravager = mob(Id.minecraft("ravager"), 100D, 10D, 0.5D, 2.5D);

    swing(ravager);

    assertThat(ravager.health()).isGreaterThan(0D);
    assertThat(ravager.damageTaken()).isCloseTo(SWING * 0.3D, within(1.0E-9D));
  }

  @Test
  void theBonusRisesWithTheLevel() {
    learn(3);
    OverflowHealMob ravager = mob(Id.minecraft("ravager"), 100D, 10D, 0.5D, 2.5D);

    swing(ravager);

    assertThat(ravager.damageTaken()).isCloseTo(SWING * 0.5D, within(1.0E-9D));
  }

  @Test
  void aBossGetsTheBonusOnly() {
    learn(3);
    OverflowHealMob dragon = mob(Id.minecraft("ender_dragon"), 200D, 20D, 0.5D, 2.5D);
    dragon.trait(EntityTrait.BOSS);

    swing(dragon);

    assertThat(dragon.health()).isGreaterThan(0D);
    assertThat(dragon.damageTaken()).isCloseTo(SWING * 0.5D, within(1.0E-9D));
  }

  @Test
  void aMobJustOverTheHealthCapIsNotExecuted() {
    learn(1);
    OverflowHealMob tough = mob(Id.minecraft("zombie"), 61D, 5D, 0.5D, 2.5D);

    swing(tough);

    assertThat(tough.health()).isGreaterThan(0D);
  }

  @Test
  void aMobAtTheHealthCapIsExecuted() {
    learn(1);
    OverflowHealMob sixty = mob(Id.minecraft("zombie"), 60D, 5D, 0.5D, 2.5D);

    swing(sixty);

    assertThat(sixty.health()).isZero();
  }

  @Test
  void aSwingExecutesNoMoreThanTheCap() {
    learn(3);
    reaper.getConfig().maxPerSwing = 2;
    List<OverflowHealMob> wounded = new ArrayList<>();
    for (int index = 0; index < 5; index++) {
      wounded.add(mob(Id.minecraft("zombie"), 60D, 12D, 0.5D + index * 0.3D, 2.5D));
    }

    swing(zombie(20D, 0.5D, 3.5D));

    assertThat(wounded.stream().filter((OverflowHealMob mob) -> mob.health() <= 0D).count()).isEqualTo(2L);
  }

  @Test
  void aPlayerUnderTheThresholdTakesTheBonusAndLives() {
    learn(1);
    PlayerRef rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(3D);

    bench.kit.hit(bench.player, (art.arcane.adapt.testkit.FakeLiving) rival, SWING, false);
    bench.advance(3);

    assertThat(rival.health()).isGreaterThan(0D);
  }

  @Test
  void aVillagerIsNeverExecuted() {
    learn(3);
    OverflowHealMob villager = mob(Id.minecraft("villager"), 20D, 2D, 0.5D, 2.5D);
    villager.trait(EntityTrait.VILLAGER);

    swing(villager);

    assertThat(villager.health()).isEqualTo(2D);
  }

  @Test
  void aSwingAtOnlyHealthyMobsKillsNothing() {
    learn(3);
    OverflowHealMob primary = zombie(20D, 0.5D, 2.5D);
    OverflowHealMob other = zombie(19D, 1.5D, 2.5D);

    swing(primary);

    assertThat(other.health()).isGreaterThan(0D);
    assertThat(primary.health()).isGreaterThan(0D);
  }

  @Test
  void theStatLinesNameTheThresholdAndTheBonus() {
    learn(1);
    StatLines first = new StatLines();
    StatLines third = new StatLines();

    reaper.addSignatureStats(1, first);
    reaper.addSignatureStats(3, third);

    assertThat(first.lines().get(0)).contains("20%");
    assertThat(third.lines().get(0)).contains("30%");
    assertThat(first.lines().get(1)).contains("30%");
    assertThat(third.lines().get(1)).contains("50%");
  }
}
