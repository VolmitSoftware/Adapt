package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Blocking, second ability: Charnel Wall drains what presses on a planted Living Wall. */
class CharnelWallTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private LivingWall wall;
  private PlagueNova nova;
  private CharnelWall ability;
  private LivingWall.Span span;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBlocking.class, "blocking");
    hits.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    hits.bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  private void learn(int level) {
    hits.learn(AbilitySlot.SECOND, level);
    wall = hits.bench.upgrade("blocking", LivingWall.class, 1);
    hits.tide(1);
    nova = hits.bench.upgrade("tragoul", PlagueNova.class, 1);
    ability = (CharnelWall) hits.bench.kit.adaptation("tragoul", "blocking", AbilitySlot.SECOND).getSignature();
  }

  private void plant() {
    FakePlayer player = hits.bench.player;
    player.setBlocking(true);
    player.setSneaking(true);
    hits.bench.adapt.post(new PlayerToggleSneakEvent(player, true));
    hits.bench.advance(25);
    player.setSneaking(false);
    hits.bench.adapt.post(new PlayerToggleSneakEvent(player, false));
    player.setBlocking(false);
    span = wall.span(player.uuid());
    assertThat(span).isNotNull();
  }

  /** A zombie {@code ahead} blocks in front of the wall's middle, {@code along} blocks to its side. */
  private FakeLiving zombie(double ahead, double along) {
    double fx = span.facing().x();
    double fz = span.facing().z();
    double length = Math.sqrt(fx * fx + fz * fz);
    fx /= length;
    fz /= length;
    double x = span.center().x() + fx * ahead - fz * along;
    double z = span.center().z() + fz * ahead + fx * along;
    return MutationKit.zombie(hits.bench.world, x, SignatureBench.Y, z);
  }

  private void pulse() {
    ability.pulse(hits.bench.player);
    hits.bench.advance(2);
  }

  @Test
  void aMobAgainstTheWallIsDrainedIntoThePlayerAtTheFirstLevel() {
    learn(1);
    plant();
    hits.bench.player.setHealth(10D);
    FakeLiving mob = zombie(1D, 0D);

    pulse();

    assertThat(mob.damageTaken()).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(hits.bench.player.health()).isCloseTo(10D + 1.5D, within(1.0E-9D));
  }

  @Test
  void aPulseSendsTheWallCueAndAStreakFromEachDrainedMob() {
    learn(1);
    plant();
    zombie(1D, 0D);

    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      pulse();

      assertThat(spy.named("charnel_wall").stream().filter((TragoulCueSpy.Sent s) -> s.args().integer("phase", -1) == 0)).isNotEmpty();
      assertThat(spy.named("charnel_wall").stream().filter((TragoulCueSpy.Sent s) -> s.args().integer("phase", -1) == 1)).isNotEmpty();
    }
  }

  @Test
  void theTopLevelDrainsMoreEachSecond() {
    learn(3);
    plant();
    FakeLiving mob = zombie(1D, 0D);

    pulse();

    assertThat(mob.damageTaken()).isCloseTo(2.5D, within(1.0E-9D));
  }

  @Test
  void aMobWithinABlockInFrontIsDrainedAndOneFurtherBackIsNot() {
    learn(1);
    plant();
    FakeLiving close = zombie(1.2D, 0D);
    FakeLiving far = zombie(4D, 0D);

    pulse();

    assertThat(close.damageTaken()).isGreaterThan(0D);
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aMobBehindTheWallIsLeftAlone() {
    learn(1);
    plant();
    FakeLiving behind = zombie(-2D, 0D);

    pulse();

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void nothingIsDrainedWithoutAStandingWall() {
    learn(1);
    FakeLiving mob = MutationKit.zombie(hits.bench.world, 0.5D, SignatureBench.Y, 2.5D);

    pulse();

    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void onlyEightMobsAreDrainedAtOnce() {
    learn(1);
    plant();
    List<FakeLiving> crowd = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      crowd.add(zombie(1D, (i - 5) * 0.4D));
    }

    pulse();

    long drained = crowd.stream().filter((FakeLiving mob) -> mob.damageTaken() > 0D).count();
    assertThat(drained).isEqualTo(8L);
  }

  @Test
  void aPlayerAgainstTheWallIsNeverDrained() {
    learn(1);
    plant();
    FakePlayer rival = hits.bench.platform.player("Rival", span.center().x() + span.facing().x(), SignatureBench.Y,
        span.center().z() + span.facing().z());

    pulse();

    assertThat(rival.damageTaken()).isZero();
  }

  @Test
  void aFarmedMobIsDrainedButFeedsNothing() {
    learn(1);
    plant();
    hits.bench.player.setHealth(10D);
    FakeLiving farmed = zombie(1D, 0D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    pulse();

    assertThat(farmed.damageTaken()).isGreaterThan(0D);
    assertThat(hits.bench.player.health()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aMobKilledAgainstTheWallBurstsInAWiderNova() {
    learn(1);
    plant();
    FakeLiving mob = zombie(1D, 0D);

    NovaTestKit.kill(hits.bench, mob);

    Double bonus = mob.data().get(TragoulNova.RADIUS_BONUS_KEY);
    assertThat(bonus).isNotNull();
    assertThat(bonus).isCloseTo(nova.getNovaRadius(1) * 0.5D, within(1.0E-9D));
  }

  @Test
  void aMobKilledAwayFromTheWallBurstsAsUsual() {
    learn(1);
    plant();
    FakeLiving mob = zombie(6D, 0D);

    NovaTestKit.kill(hits.bench, mob);

    assertThat(mob.data().get(TragoulNova.RADIUS_BONUS_KEY)).isNull();
  }

  @Test
  void aWallThatHasGoneLeavesTheNovaAlone() {
    learn(1);
    FakeLiving mob = MutationKit.zombie(hits.bench.world, 0.5D, SignatureBench.Y, 2.5D);

    NovaTestKit.kill(hits.bench, mob);

    assertThat(mob.data().get(TragoulNova.RADIUS_BONUS_KEY)).isNull();
  }

  @Test
  void theWallCellsThemselvesCount() {
    learn(1);
    plant();
    BlockRef cell = span.blocks().get(0);
    FakeLiving touching = MutationKit.zombie(hits.bench.world, cell.x() + 0.5D, SignatureBench.Y, cell.z() + 0.5D);

    pulse();

    assertThat(touching.damageTaken()).isGreaterThan(0D);
  }
}
