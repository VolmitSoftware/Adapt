package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeLoot;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Golemancy leading Discovery, first ability: Sic at a far block surveys it at once and a golem holds it as a lookout. */
class PathfinderTest extends GolemAbilityTest {
  private static final int Y = (int) SignatureBench.Y;
  private static final int AHEAD = 40;
  private static final Id TABLE = Id.minecraft("chests/simple_dungeon");
  private static final Id SPEED = Id.minecraft("speed");

  private FakeLoot loot;
  private final List<Mark> outlines = new CopyOnWriteArrayList<>();
  private final List<Mark> boxes = new CopyOnWriteArrayList<>();

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillDiscovery.class;
  }

  @Override
  String partner() {
    return "discovery";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @BeforeEach
  void ports() {
    loot = FakeLoot.install();
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style, int ticks) {
        outlines.add(new Mark(viewer.uuid(), entity.uuid(), entity.location(), ticks));
        return true;
      }

      @Override
      public boolean box(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style, int ticks) {
        boxes.add(new Mark(viewer.uuid(), null, minimum, ticks));
        return true;
      }
    });
  }

  @AfterEach
  void release() {
    AdaptPorts.uninstall(MarkPort.class);
    loot.close();
  }

  @Test
  void sicAtAFarBlockOutlinesTheCreaturesAndTheLootThereAndSendsAGolemAtOnce() {
    Pathfinder pathfinder = ready(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, AHEAD + 0.5D);
    dungeonChest(4, AHEAD + 2);
    bench.world.set(-3, Y, AHEAD, "spawner");
    GolemRig.Golem golem = golem(2.5D);
    List<AdaptEffectEvent> cues = watchCues();

    pathfinder.sicked(bench.player, target());

    assertThat(outlines).extracting(Mark::entity).contains(zombie.uuid());
    bench.advance(12);
    assertThat(boxes).extracting((Mark mark) -> mark.at().blockX() + ":" + mark.at().blockZ())
        .contains("4:" + (AHEAD + 2), "-3:" + AHEAD);
    assertThat(golem.mob().hasPath()).as("path").isTrue();
    assertThat(golem.mob().hasEffect(SPEED)).as("speed").isTrue();
    assertThat(golem.mob().effect(SPEED).amplifier()).isEqualTo(1);
    assertThat(named(cues, GolemancyDeclarations.CUE_PATHFINDER)).hasSize(1);
    assertThat(pathfinder.watching(bench.player)).as("watching").isTrue();
  }

  @Test
  void aPlayerChestInTheSurveyIsNotOutlinedButADungeonChestIs() {
    Pathfinder pathfinder = ready(1);
    bench.world.set(-4, Y, AHEAD, "chest");
    dungeonChest(4, AHEAD);

    pathfinder.sicked(bench.player, target());
    bench.advance(12);

    assertThat(boxes).extracting((Mark mark) -> mark.at().blockX()).containsExactly(4);
  }

  @Test
  void playersAreNeverRevealed() {
    Pathfinder pathfinder = ready(3);
    FakePlayer rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, AHEAD + 0.5D);

    pathfinder.sicked(bench.player, target());
    bench.advance(12);

    assertThat(outlines).extracting(Mark::entity).doesNotContain(rival.uuid(), bench.player.uuid());
  }

  @Test
  void levelOneSurveysSixteenBlocksAroundTheTarget() {
    Pathfinder pathfinder = ready(1);
    FakeLiving edge = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, AHEAD + 20.5D);

    pathfinder.sicked(bench.player, target());
    bench.advance(12);

    assertThat(outlines).extracting(Mark::entity).doesNotContain(edge.uuid());
  }

  @Test
  void levelThreeSurveysThirtyTwoBlocksAroundTheTargetFromFartherAway() {
    Pathfinder pathfinder = ready(3);
    FakeLiving edge = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, AHEAD + 0.5D);
    FakeLiving distant = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 90.5D);

    pathfinder.sicked(bench.player, bench.world.blockAt(0, Y - 1, 90));
    bench.advance(12);

    assertThat(outlines).extracting(Mark::entity).contains(distant.uuid()).doesNotContain(edge.uuid());
    assertThat(Pathfinder.byLevel(pathfinder.getConfig().rangeByLevel, 3)).isEqualTo(128D);
    assertThat(Pathfinder.byLevel(pathfinder.getConfig().surveyRadiusByLevel, 3)).isEqualTo(32D);
  }

  @Test
  void aTargetBeyondTheLevelReachIsNotSurveyed() {
    Pathfinder pathfinder = ready(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 90.5D);

    pathfinder.sicked(bench.player, bench.world.blockAt(0, Y - 1, 90));
    bench.advance(12);

    assertThat(outlines).extracting(Mark::entity).doesNotContain(zombie.uuid());
    assertThat(pathfinder.watching(bench.player)).isFalse();
  }

  @Test
  void aSecondSicInsideTheCooldownSurveysNothing() {
    Pathfinder pathfinder = ready(1);
    MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, AHEAD + 0.5D);
    pathfinder.sicked(bench.player, target());
    bench.advance(12);
    int first = outlines.size();

    pathfinder.sicked(bench.player, target());
    bench.advance(12);

    assertThat(first).isPositive();
    assertThat(outlines).hasSize(first);
    assertThat(pathfinder.cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(pathfinder.cooldownMillis(3)).isEqualTo(10_000L);
  }

  @Test
  void theLookoutRefreshesTheSurveyAroundItselfUntilRecalled() {
    Pathfinder pathfinder = ready(1);
    pathfinder.getConfig().refreshTicks = 1;
    GolemRig.Golem golem = golem(2.5D);
    pathfinder.sicked(bench.player, target());
    bench.advance(12);
    golem.mob().moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, AHEAD + 0.5D));
    FakeLiving late = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, AHEAD + 4.5D);
    int before = outlines.size();

    refreshOnce(pathfinder);
    bench.advance(12);

    assertThat(outlines).extracting(Mark::entity).contains(late.uuid());
    assertThat(outlines.size()).isGreaterThan(before);

    pathfinder.recall(bench.player);
    int afterRecall = outlines.size();
    refreshOnce(pathfinder);
    bench.advance(12);

    assertThat(pathfinder.watching(bench.player)).isFalse();
    assertThat(outlines).hasSize(afterRecall);
  }

  @Test
  void aLookoutEndsWhenTheOwnerWalksBackToIt() {
    Pathfinder pathfinder = ready(1);
    pathfinder.getConfig().refreshTicks = 1;
    GolemRig.Golem golem = golem(2.5D);
    pathfinder.sicked(bench.player, target());
    bench.advance(12);
    golem.mob().moveTo(new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    refreshOnce(pathfinder);
    bench.advance(2);

    assertThat(pathfinder.watching(bench.player)).isFalse();
  }

  @Test
  void withoutAFollowingGolemTheSurveyStillRuns() {
    Pathfinder pathfinder = ready(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, AHEAD + 0.5D);

    pathfinder.sicked(bench.player, target());
    bench.advance(12);

    assertThat(outlines).extracting(Mark::entity).contains(zombie.uuid());
    assertThat(pathfinder.watching(bench.player)).isFalse();
  }

  private Pathfinder ready(int level) {
    learn(level);
    learnReads();
    return handler(Pathfinder.class);
  }

  private void learnReads() {
    bench.upgrade("discovery", Omniscience.class, 1);
  }

  private BlockRef target() {
    return bench.world.blockAt(0, Y - 1, AHEAD);
  }

  private void dungeonChest(int x, int z) {
    bench.world.set(x, Y, z, "chest");
    loot.container(bench.world.blockAt(x, Y, z), TABLE);
  }

  private GolemRig.Golem golem(double z) {
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, z);
    when(golem.state().mode()).thenReturn(GolemMode.FOLLOW);
    return golem;
  }

  /** Lets the lookout's one-tick timer run out and ticks the ability once. */
  private void refreshOnce(Pathfinder pathfinder) {
    try {
      Thread.sleep(70L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
    pathfinder.onTick();
    bench.advance(2);
  }

  private record Mark(UUID viewer, UUID entity, Loc at, int ticks) {
  }
}
