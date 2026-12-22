package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TragOul leading Architect, third ability: Bone Sentinel turns a servant raised on a settled build of your own into
 * a post that never leaves. The fake world cannot spawn a real skeleton, so the servant is the bench's test mob.
 */
class BoneSentinelTest {
  private static final int Y = SignatureBench.Y;
  private static final long SETTLED = 11L * 60L * 1000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillArchitect.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    servants = new ServantBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aServantRaisedOnASettledBuildHoldsItsPostForever() {
    learn(1);
    build(64);
    clock.advance(SETTLED);

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servants.pack.order(servant).mode()).isEqualTo(ServantOrder.Mode.HOLD);
    assertThat(servants.pack.expiresAt(servant)).isEqualTo(art.arcane.adapt.content.minion.ServantPack.NEVER_EXPIRES);
  }

  @Test
  void aBuildOfFewerThanSixtyFourBlocksMakesNoSentinel() {
    learn(1);
    build(63);
    clock.advance(SETTLED);

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servants.pack.order(servant).mode()).isNotEqualTo(ServantOrder.Mode.HOLD);
  }

  @Test
  void aFreshPadDoesNotCount() {
    learn(1);
    build(72);

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servants.pack.order(servant).mode()).isNotEqualTo(ServantOrder.Mode.HOLD);
  }

  @Test
  void aNewSentinelSendsTheOldestAwayBeyondTheLevelCap() {
    learn(1);
    build(64);
    clock.advance(SETTLED);
    ServantTestRaise.ServantTestMob first = servants.raise();
    ServantTestRaise.ServantTestMob second = servants.raise();
    bench.advance(40);

    assertThat(first.isValid() && !first.isDead()).isFalse();
    assertThat(second.isValid() && !second.isDead()).isTrue();
  }

  @Test
  void levelThreeHoldsThreeAtOnce() {
    learn(3);
    build(64);
    clock.advance(SETTLED);
    ServantTestRaise.ServantTestMob a = servants.raise();
    ServantTestRaise.ServantTestMob b = servants.raise();
    ServantTestRaise.ServantTestMob c = servants.raise();
    bench.advance(40);

    assertThat(a.isValid() && !a.isDead()).isTrue();
    assertThat(b.isValid() && !b.isDead()).isTrue();
    assertThat(c.isValid() && !c.isDead()).isTrue();
  }

  @Test
  void breakingTheBuildSendsTheSentinelAway() {
    learn(1);
    build(64);
    clock.advance(SETTLED);
    ServantTestRaise.ServantTestMob servant = servants.raise();
    for (int x = -4; x <= 4; x++) {
      for (int z = 2; z <= 9; z++) {
        bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of("air"));
      }
    }

    BoneSentinel sentinel = bench.handler("tragoul", "architect", AbilitySlot.THIRD, BoneSentinel.class);
    clock.advance(11000L);
    sentinel.onTick();
    bench.advance(4);

    assertThat(servant.isValid() && !servant.isDead()).isFalse();
  }

  private void learn(int level) {
    bench.ability("tragoul", "architect", AbilitySlot.THIRD, level);
    assertThat(bench.handler("tragoul", "architect", AbilitySlot.THIRD, BoneSentinel.class)).isNotNull();
  }

  /** Places {@code count} blocks of the player's own in a pad near the feet. */
  private void build(int count) {
    int placed = 0;
    for (int z = 2; z <= 9 && placed < count; z++) {
      for (int x = -4; x <= 4 && placed < count; x++) {
        BlockRef block = bench.world.blockAt(x, Y, z);
        bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of("stone_bricks"));
        bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"),
            bench.world.blockAt(x, Y - 1, z), new FakeItem(Id.minecraft("stone_bricks"), 1), Hand.MAIN_HAND));
        placed++;
      }
    }
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
