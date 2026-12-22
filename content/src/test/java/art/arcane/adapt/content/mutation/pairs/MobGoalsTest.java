package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MobGoalsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final MobGoals.Watch watch = new MobGoals.Watch();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAvoidingMobWalksJustPastTheEdgeAndStopsOutside() {
    RootsTest.Mob golem = RootsTest.Mob.at(bench.platform, "iron_golem", 0D);
    RootsTest.Mob creeper = RootsTest.Mob.at(bench.platform, "creeper", 3D);

    assertThat(MobGoals.avoid(creeper, golem, 8D, 100)).isTrue();

    List<AdaptGoal> goals = creeper.goalList().adapt();
    assertThat(goals).hasSize(1);
    AdaptGoal avoid = goals.get(0);
    assertThat(avoid.key()).isEqualTo(MobGoals.AVOID);
    assertThat(avoid.shouldActivate()).isTrue();
    avoid.start();
    avoid.tick();
    assertThat(creeper.pathedTo.x()).isCloseTo(8D + MobGoals.PAST_EDGE, within(1.0E-9D));
    assertThat(creeper.pathedTo.x() - 8D).isLessThanOrEqualTo(4D);

    creeper.moveTo(new Loc(bench.world, 9.5D, SignatureBench.Y, 0D));
    assertThat(avoid.shouldStayActive()).isFalse();
    avoid.stop();
    assertThat(creeper.hasPath()).isFalse();

    bench.advance(100);
    assertThat(avoid.shouldActivate()).isFalse();
    bench.advance(20);
    assertThat(creeper.goalList().adapt()).isEmpty();
  }

  @Test
  void bossesIgnoreAvoidAndBlind() {
    RootsTest.Mob golem = RootsTest.Mob.at(bench.platform, "iron_golem", 0D);
    RootsTest.Mob warden = RootsTest.Mob.at(bench.platform, "warden", 3D);

    assertThat(MobGoals.avoid(warden, golem, 8D, 100)).isFalse();
    assertThat(MobGoals.blind(warden, 100, 3D)).isFalse();
    assertThat(warden.goalList().adapt()).isEmpty();
  }

  @Test
  void withoutGoalsTheMobWalksOutOnce() {
    RootsTest.Mob golem = RootsTest.Mob.at(bench.platform, "iron_golem", 0D);
    RootsTest.Mob spigot = bench.platform.world().add(new NoGoals(Id.minecraft("zombie"),
        new Loc(bench.world, 0D, SignatureBench.Y, 2D)));

    assertThat(MobGoals.avoid(spigot, golem, 6D, 100)).isTrue();

    assertThat(spigot.pathedTo.z()).isCloseTo(6D + MobGoals.PAST_EDGE, within(1.0E-9D));
  }

  @Test
  void aBlindedMobDropsItsTargetAndCannotTakeAFarOne() {
    RootsTest.Mob skeleton = RootsTest.Mob.at(bench.platform, "skeleton", 2D);
    FakePlayer near = bench.platform.player("Near", 4D, SignatureBench.Y, 0D);
    FakePlayer distant = bench.platform.player("Far", 20D, SignatureBench.Y, 0D);
    skeleton.setTarget(bench.player);

    assertThat(MobGoals.blind(skeleton, 60, 3D)).isTrue();

    assertThat(skeleton.target()).isNull();
    assertThat(MobGoals.blinded(skeleton)).isTrue();
    EntityTargetEvent far = new EntityTargetEvent(skeleton, distant, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    watch.on(far);
    assertThat(far.isCancelled()).isTrue();
    EntityTargetEvent close = new EntityTargetEvent(skeleton, near, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    watch.on(close);
    assertThat(close.isCancelled()).isFalse();

    bench.advance(60);
    EntityTargetEvent later = new EntityTargetEvent(skeleton, distant, EntityTargetEvent.Reason.CLOSEST_PLAYER);
    watch.on(later);
    assertThat(later.isCancelled()).isFalse();
    assertThat(MobGoals.blinded(skeleton)).isFalse();
  }

  /** A mob on a server without the goal API, where {@code goals()} throws as it does on Spigot. */
  private static final class NoGoals extends RootsTest.Mob {
    NoGoals(Id type, Loc at) {
      super(type, at);
    }

    @Override
    public MobGoalsRef goals() {
      throw new IllegalStateException("No mob goals factory registered in BukkitHosts");
    }
  }
}
