package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Agility, third ability: Pounce Strike executes past Death Mark's cap after a dash or wall release. */
class PounceStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PounceStrike pounce;
  private DeathMark mark;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level, int markLevel) {
    StealthAgility.learn(bench, level, markLevel);
    pounce = bench.handler("stealth", "agility", AbilitySlot.THIRD, PounceStrike.class);
    mark = bench.upgrade("stealth", DeathMark.class, markLevel);
  }

  private StealthPairMob mob(String type, double health) {
    StealthPairMob mob = StealthPairMob.at(bench.world, 2.5D, SignatureBench.Y, 0.5D, type);
    mob.setAttributeBase(Attributes.MAX_HEALTH, health);
    mob.setHealth(health);
    return mob;
  }

  private boolean killed(StealthPairMob mob) {
    return bench.kit.hit(bench.player, mob, 1D, false).damage() >= mob.health();
  }

  @Test
  void aHitAfterADashOnAnUnawareRavagerExecutesItAtTheTopLevel() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob ravager = mob("ravager", 100D);

    pounce.approach(bench.player);

    assertThat(killed(ravager)).isTrue();
  }

  @Test
  void aCreatureThatCouldSeeTheDashBeginIsNotEligible() {
    learn(3, 3);
    StealthPairMob watcher = mob("ravager", 100D);
    pounce.approach(bench.player);
    PairTests.unseen(bench);

    assertThat(killed(watcher)).isFalse();
  }

  @Test
  void aCreatureAlreadyHuntingYouIsNotEligible() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob ravager = mob("ravager", 100D);
    ravager.setTarget(bench.player);

    pounce.approach(bench.player);

    assertThat(killed(ravager)).isFalse();
  }

  @Test
  void claimedCreaturesKeepPlainDeathMarkRules() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob villager = mob("villager", 100D);
    StealthPairMob trader = mob("wandering_trader", 100D);

    pounce.approach(bench.player);

    assertThat(killed(villager)).isFalse();
    assertThat(killed(trader)).isFalse();
    assertThat(pounce.wouldKill(bench.player, villager)).isFalse();
  }

  @Test
  void itFiresWhileDeathMarkCoolsAndLeavesItsCooldownAlone() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob ravager = mob("ravager", 100D);
    assertThat(mark.spendExecution(bench.player, ravager, false, false)).isTrue();
    assertThat(mark.spendExecution(bench.player, ravager, false, false)).isFalse();

    pounce.approach(bench.player);

    assertThat(killed(ravager)).isTrue();
    assertThat(bench.ready(pounce)).isFalse();
  }

  @Test
  void theExecutionStartsNoDeathMarkCooldownAndPaysNoDeathMarkExperience() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob ravager = mob("ravager", 100D);
    double before = bench.profile.getData().getSkillLine("stealth").getXp();

    pounce.approach(bench.player);
    killed(ravager);

    assertThat(bench.profile.getData().getSkillLine("stealth").getXp()).isEqualTo(before);
    assertThat(mark.spendExecution(bench.player, ravager, false, false)).isTrue();
  }

  @Test
  void aHitPastTheWindowIsOrdinary() {
    learn(3, 3);
    pounce.getConfig().windowMillis = -1L;
    PairTests.unseen(bench);
    StealthPairMob ravager = mob("ravager", 100D);

    pounce.approach(bench.player);

    assertThat(killed(ravager)).isFalse();
  }

  @Test
  void theRaisedCapGrowsWithTheLevel() {
    learn(1, 1);
    PairTests.unseen(bench);
    StealthPairMob tough = mob("ravager", 70D);
    StealthPairMob frail = mob("ravager", 60D);

    pounce.approach(bench.player);

    assertThat(killed(tough)).isFalse();
    assertThat(killed(frail)).isTrue();
    assertThat(pounce.getConfig().capMultByLevel).containsExactly(1.5D, 2D, 2.5D);
  }

  @Test
  void aCreatureTheTopLevelReachesIsOutOfTheFirstLevelsReach() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob giant = mob("ravager", 180D);
    StealthPairMob beyond = mob("ravager", 200D);

    pounce.approach(bench.player);

    assertThat(killed(giant)).isTrue();
    assertThat(killed(beyond)).isFalse();
  }

  @Test
  void playersBossesAndWardensAreNeverExecuted() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob warden = mob("warden", 100D);
    StealthPairMob guardian = mob("elder_guardian", 80D);
    FakePlayer rival = new FakePlayer("Rival", new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D));

    pounce.approach(bench.player);

    assertThat(killed(warden)).isFalse();
    assertThat(killed(guardian)).isFalse();
    assertThat(pounce.wouldKill(bench.player, rival)).isFalse();
  }

  @Test
  void aWallReleaseOpensThePounceWindow() {
    learn(3, 3);
    StealthPairMob ravager = mob("ravager", 100D);
    ravager.moveTo(ravager.location().withRotation(90F, 0F));
    StealthAgility.latch(bench);
    StealthAgility.move(bench);

    StealthAgility.jump(bench);

    assertThat(killed(ravager)).isTrue();
  }

  @Test
  void withoutADashOrReleaseTheHitIsOrdinary() {
    learn(3, 3);
    PairTests.unseen(bench);
    StealthPairMob ravager = mob("ravager", 100D);

    assertThat(killed(ravager)).isFalse();
  }
}
