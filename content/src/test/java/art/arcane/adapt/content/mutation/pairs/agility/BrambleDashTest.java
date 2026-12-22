package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Herbalism, second ability: Bramble Dash roots what a dash or slide passes in thorns. */
class BrambleDashTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashRootsAZombieForOneSecondAndPricksItEveryHalfSecondAtLevelOne() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    dash();
    assertThat(Roots.rooted(zombie)).isTrue();
    bench.advance(15);
    assertThat(Roots.rooted(zombie)).isTrue();
    bench.advance(10);

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(zombie.health()).isEqualTo(18D);
  }

  @Test
  void levelThreeHoldsTwoSecondsAndPricksFourTimes() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    dash();
    bench.advance(35);
    assertThat(Roots.rooted(zombie)).isTrue();
    bench.advance(10);

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(zombie.health()).isEqualTo(16D);
  }

  @Test
  void aSlideRootsToo() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);
    bench.advance(1);

    assertThat(Roots.rooted(zombie)).isTrue();
  }

  @Test
  void onePassRootsAtMostFourCreaturesAtLevelOne() {
    learn(1);
    List<AgilityMob> pack = List.of(AgilityMob.at(bench, "zombie", 0.5D, 1.5D), AgilityMob.at(bench, "zombie", 1.5D, 0.5D),
        AgilityMob.at(bench, "zombie", -0.5D, 0.5D), AgilityMob.at(bench, "zombie", 0.5D, -0.5D),
        AgilityMob.at(bench, "zombie", 1.2D, 1.2D));

    dash();

    assertThat(pack.stream().filter(Roots::rooted).count()).isEqualTo(4L);
  }

  @Test
  void aPlayerPassedIsSlowedButNeitherRootedNorPricked() {
    learn(3);
    FakePlayer other = bench.platform.player("Other", 0.5D, SignatureBench.Y, 1.5D);
    other.setHealth(20D);

    dash();
    bench.advance(20);

    assertThat(other.effect(SLOWNESS)).isNotNull();
    assertThat(other.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(Roots.rooted(other)).isFalse();
    assertThat(other.health()).isEqualTo(20D);
  }

  @Test
  void aSecondDashInsideTheSpacingRootsNothing() {
    learn(1);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    BrambleDash handler = bench.handler("agility", "herbalism", AbilitySlot.SECOND, BrambleDash.class);
    dash();
    assertThat(Roots.rooted(first)).isTrue();
    assertThat(bench.ready(handler)).isFalse();

    bench.advance(30);
    AgilityMob second = AgilityMob.at(bench, "zombie", 1.5D, 0.5D);
    dash();

    assertThat(Roots.rooted(second)).isFalse();
  }

  @Test
  void aDashPastNothingKeepsTheAbilityReady() {
    learn(1);
    BrambleDash handler = bench.handler("agility", "herbalism", AbilitySlot.SECOND, BrambleDash.class);

    dash();

    assertThat(bench.ready(handler)).isTrue();
  }

  private void dash() {
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(2);
  }

  private void learn(int level) {
    bench.ability("agility", "herbalism", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
