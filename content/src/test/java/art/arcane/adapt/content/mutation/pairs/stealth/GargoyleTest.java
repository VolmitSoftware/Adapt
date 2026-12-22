package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Agility, first ability: Gargoyle veils a latched player from mobs and dives onto a marked creature. */
class GargoyleTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner sky;
  private Gargoyle gargoyle;
  private PounceStrike pounce;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level, int mark) {
    sky = StealthAgility.learn(bench, level, mark);
    gargoyle = bench.handler("stealth", "agility", AbilitySlot.FIRST, Gargoyle.class);
    pounce = bench.handler("stealth", "agility", AbilitySlot.THIRD, PounceStrike.class);
  }

  @Test
  void aLatchedPlayerIsUnseenByAMobWatchingFromCloseBy() {
    learn(1, 3);
    StealthPairMob watcher = PairTests.watcher(bench, 3D);
    assertThat(StealthKit.unseenBy(bench.player, watcher)).isFalse();

    StealthAgility.latch(bench);

    assertThat(sky.latch.latched(bench.player.uuid())).isTrue();
    assertThat(StealthKit.unseenBy(bench.player, watcher)).isTrue();
  }

  @Test
  void theVeilTimeScalesWithTheLevel() {
    learn(1, 3);
    assertThat(gargoyle.getConfig().veilMillisByLevel).containsExactly(6_000L, 9_000L, 12_000L);
    assertThat(gargoyle.getConfig().diveRangeByLevel).containsExactly(8D, 12D, 16D);
  }

  @Test
  void theVeilEndsAndTheLatchThenSlides() {
    learn(1, 3);
    gargoyle.getConfig().veilMillisByLevel = new long[]{0L, 0L, 0L};
    StealthPairMob watcher = PairTests.watcher(bench, 3D);
    StealthAgility.latch(bench);
    assertThat(sky.latch.latched(bench.player.uuid())).as("latched first").isTrue();

    StealthAgility.move(bench);

    assertThat(sky.latch.latched(bench.player.uuid())).as("latch let go").isFalse();
    assertThat(StealthKit.unseenBy(bench.player, watcher)).as("seen again").isFalse();
  }

  @Test
  void anotherPlayerLookingAtTheLatchedPlayerSeesThem() {
    learn(1, 3);
    StealthAgility.latch(bench);
    FakePlayer watcher = new FakePlayer("Watcher", new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D));
    watcher.moveTo(watcher.location().withRotation(90F, 0F));

    assertThat(StealthKit.unseenBy(bench.player, watcher)).isFalse();
  }

  @Test
  void aDiveLandsOnATargetFifteenBlocksAwayAtTheTopLevel() {
    learn(3, 3);
    StealthPairMob ravager = StealthAgility.mobWest(bench, 15D, 100D, "ravager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    StealthAgility.jump(bench);
    StealthAgility.fly(bench, 14);

    assertThat(ravager.health()).isLessThanOrEqualTo(0D);
    assertThat(bench.player.location().x()).isLessThan(-10D);
  }

  @Test
  void aDiveHitCountsAsAPounceOutsideTheDashWindow() throws InterruptedException {
    learn(3, 3);
    pounce.getConfig().windowMillis = 1L;
    StealthPairMob ravager = StealthAgility.mobWest(bench, 12D, 100D, "ravager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    StealthAgility.jump(bench);
    Thread.sleep(20L);
    StealthAgility.fly(bench, 12);

    assertThat(ravager.health()).isLessThanOrEqualTo(0D);
  }

  @Test
  void aTargetThatTurnsOnYouMidDiveIsStillKilled() {
    learn(3, 3);
    StealthPairMob ravager = StealthAgility.mobWest(bench, 12D, 100D, "ravager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    StealthAgility.jump(bench);
    StealthAgility.fly(bench, 3);
    ravager.setTarget(bench.player);
    StealthAgility.fly(bench, 12);

    assertThat(ravager.health()).isLessThanOrEqualTo(0D);
  }

  @Test
  void aWallInTheWayRefusesTheDiveAndSpendsNoCooldown() {
    learn(3, 3);
    StealthPairMob ravager = StealthAgility.mobWest(bench, 12D, 100D, "ravager");
    bench.world.set(-5, SignatureBench.Y, 0, "stone");
    bench.world.set(-5, SignatureBench.Y + 1, 0, "stone");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    StealthAgility.jump(bench);
    StealthAgility.fly(bench, 14);

    assertThat(ravager.health()).isEqualTo(ravager.maxHealth());
    assertThat(bench.ready(pounce)).isTrue();
  }

  @Test
  void aDiveStopsWhereAWallAppearsMidFlight() {
    learn(3, 3);
    StealthPairMob ravager = StealthAgility.mobWest(bench, 12D, 100D, "ravager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    StealthAgility.jump(bench);
    StealthAgility.fly(bench, 3);
    double stoppedAt = bench.player.location().x();
    bench.world.set((int) Math.floor(stoppedAt) - 3, SignatureBench.Y, 0, "stone");
    bench.world.set((int) Math.floor(stoppedAt) - 3, SignatureBench.Y + 1, 0, "stone");
    bench.world.set((int) Math.floor(stoppedAt) - 2, SignatureBench.Y, 0, "stone");
    bench.world.set((int) Math.floor(stoppedAt) - 2, SignatureBench.Y + 1, 0, "stone");
    StealthAgility.fly(bench, 12);

    assertThat(ravager.health()).isEqualTo(ravager.maxHealth());
    assertThat(bench.player.location().x()).isGreaterThan(stoppedAt - 6D);
  }

  @Test
  void aDiveKillGivesBackOneMidAirCharge() {
    learn(3, 3);
    StealthPairMob ravager = StealthAgility.mobWest(bench, 12D, 100D, "ravager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);
    sky.charges.put(bench.player.uuid(), 0);

    StealthAgility.jump(bench);
    StealthAgility.fly(bench, 12);

    assertThat(ravager.health()).isLessThanOrEqualTo(0D);
    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void aDiveWhilePounceStrikeCoolsOnlyOpensDeathMark() {
    learn(1, 1);
    DeathMark mark = bench.upgrade("stealth", DeathMark.class, 1);
    PairTests.unseen(bench);
    StealthPairMob first = StealthAgility.mobWest(bench, 2D, 60D, "pillager");
    pounce.approach(bench.player);
    assertThat(bench.kit.hit(bench.player, first, 1D, false).damage()).isGreaterThanOrEqualTo(first.health());
    assertThat(bench.ready(pounce)).isFalse();
    first.remove();
    StealthPairMob second = StealthAgility.mobWest(bench, 6D, mark.getHealthCap(1) / 2D, "pillager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    StealthAgility.jump(bench);
    StealthAgility.fly(bench, 8);

    assertThat(second.health()).isGreaterThan(0D);
    StealthCore.of(bench.registry.getSkill("stealth")).markSeen(bench.player, second);
    assertThat(bench.kit.hit(bench.player, second, 1D, false).damage()).isGreaterThanOrEqualTo(second.health());
  }

  @Test
  void aCreatureAPounceWouldKillGetsTheSigilAndAClaimedOneDoesNot() {
    learn(3, 3);
    StealthPairMob pillager = StealthAgility.mobWest(bench, 6D, 100D, "ravager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    gargoyle.scan(bench.player);
    assertThat(gargoyle.sigilTarget(bench.player.uuid())).isEqualTo(pillager.uuid());

    pillager.remove();
    StealthPairMob villager = StealthAgility.mobWest(bench, 6D, 20D, "villager");
    gargoyle.scan(bench.player);
    assertThat(villager.isValid()).isTrue();
    assertThat(gargoyle.sigilTarget(bench.player.uuid())).isNull();
  }

  @Test
  void aCreatureOverTheRaisedCapGetsNoSigil() {
    learn(1, 1);
    StealthAgility.mobWest(bench, 6D, 100D, "ravager");
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);

    gargoyle.scan(bench.player);

    assertThat(gargoyle.sigilTarget(bench.player.uuid())).isNull();
  }

  @Test
  void aDiveAtAPlayerWaitsForTheWarningAndNeverKills() {
    learn(3, 3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, -11.5D, SignatureBench.Y, 0.5D)));
    StealthAgility.latch(bench);
    StealthAgility.faceWest(bench);
    StealthAgility.move(bench);
    double health = rival.health();

    StealthAgility.jump(bench);
    bench.player.setVelocity(Vec3.ZERO);
    Vec3 waiting = bench.player.velocity();
    bench.advance(5);
    assertThat(bench.player.velocity()).isEqualTo(waiting);
    StealthAgility.fly(bench, 26);

    assertThat(bench.player.location().x()).isLessThan(-8D);
    assertThat(rival.health()).isEqualTo(health);
  }
}
