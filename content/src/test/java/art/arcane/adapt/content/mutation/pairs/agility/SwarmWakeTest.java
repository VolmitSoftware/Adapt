package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Herbalism, third ability: Swarm Wake sends bees after what a fast runner fights. */
class SwarmWakeTest {
  private static final Id BEE = Id.minecraft("bee");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHerbalism.class));
    bench.world.spawns(BEE, (Loc at) -> new AgilityMob(BEE, at));
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("short_grass"));
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void aHitAtSpeedSendsTwoBeesAfterTheTargetAtLevelOne() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    AgilityParents.topSpeed(bench);

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(1);

    assertThat(summoned()).hasSize(2);
    assertThat(summoned()).allSatisfy((EntityRef bee) -> assertThat(((MobRef) bee).target()).isSameAs(zombie));
  }

  @Test
  void levelThreeSendsFourAndBeingHitCallsThemToo() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    AgilityParents.topSpeed(bench);

    AgilityParents.struck(bench, zombie);
    bench.advance(1);

    assertThat(summoned()).hasSize(4);
  }

  @Test
  void theBeesLeaveAfterEightSeconds() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    AgilityParents.topSpeed(bench);
    bench.kit.hit(bench.player, zombie, 1D, false);

    bench.advance(161);

    assertThat(summoned()).isEmpty();
  }

  @Test
  void aSlowRunCallsNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(1);

    assertThat(summoned()).isEmpty();
  }

  @Test
  void aPlayerNeverCallsTheSwarm() {
    learn(3);
    FakePlayer other = bench.platform.player("Other", 3.5D, SignatureBench.Y, 0.5D);
    AgilityParents.topSpeed(bench);

    bench.kit.hit(bench.player, other, 1D, false);
    bench.advance(1);

    assertThat(summoned()).isEmpty();
  }

  @Test
  void noMoreThanEightSummonedBeesFlyForOnePlayer() {
    learn(3);
    AgilityParents.topSpeed(bench);
    for (int i = 0; i < 3; i++) {
      bench.kit.hit(bench.player, AgilityMob.at(bench, "zombie", 3.5D, 0.5D + i), 1D, false);
    }
    bench.advance(1);

    assertThat(summoned()).hasSize(SummonedBees.MAX_PER_PLAYER);
  }

  @Test
  void oneTargetCallsOneSwarmEveryTenSeconds() {
    learn(1);
    Clock clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    AgilityParents.topSpeed(bench);
    bench.kit.hit(bench.player, zombie, 1D, false);
    assertThat(summoned()).hasSize(2);

    clock.advance(9_000L);
    bench.kit.hit(bench.player, zombie, 1D, false);
    assertThat(summoned()).hasSize(2);

    clock.advance(1_000L);
    bench.kit.hit(bench.player, zombie, 1D, false);
    assertThat(summoned()).hasSize(4);
  }

  private List<EntityRef> summoned() {
    return bench.world.entities().stream().filter((EntityRef entity) -> entity.isValid() && SummonedBees.isSummoned(entity))
        .toList();
  }

  private void learn(int level) {
    bench.ability("agility", "herbalism", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 3);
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
