package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The pack statue on a fake world, one test per path: the beats it plays, that the packed item is handed over exactly
 * once whichever way the pack ends, and that every display is gone afterwards.
 */
class PackRiteTest {
  private static final String FULL = "";
  private static final String SIMPLE = "[effects]\nmode = \"SIMPLE\"\n";
  private static final Id IRON_PLACE = Id.minecraft("block.iron_trapdoor.close");

  private StatueStage stage;
  private final AtomicInteger delivered = new AtomicInteger();
  private int deliveredAt = -1;

  @BeforeEach
  void stage() {
    stage = new StatueStage();
  }

  @AfterEach
  void clear() {
    stage.close();
  }

  @Test
  void stasisOneGathersHoldsForTheChannelSlamsSettlesAndCarriesTheItemToTheOwner() {
    PackBeats beats = PackBeats.channelled(30);
    stage.run(FULL, () -> {
      PackShow show = open(beats, PackRite.Ending.CARRY);
      assertThat(show).isInstanceOf(PackRite.class);
      show.start();
      stage.runUntil(60);
      assertThat(show.sealed()).isNotDone();
      assertThat(cube().size()).isZero();
      show.commit();
      int committedAt = stage.now();
      stage.runUntil(committedAt + beats.swap() - beats.commit() + PackBeats.STEP);
      assertThat(show.sealed()).isDone();
      show.packed(this::deliver);
      stage.runUntil(400);
    });

    List<StatueStage.Heard> placed = stage.heard(IRON_PLACE);
    assertThat(placed).hasSize(5);
    assertThat(placed.subList(0, 4)).extracting(StatueStage.Heard::tick).containsExactly(
        beats.landed(0), beats.landed(1), beats.landed(2), beats.commit());
    assertThat(placed.subList(0, 4)).extracting(StatueStage.Heard::pitch).containsExactly(0.9F, 1.0333333F, 1.1666666F, 1.3F);
    assertThat(stage.heard(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE)).extracting(StatueStage.Heard::tick).containsExactly(0);
    assertThat(stage.heard(Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE)).hasSize(1);
    int sealedAt = placed.get(4).tick();
    assertThat(sealedAt).isGreaterThan(60);
    verify(stage.golem).setInvisible(true);
    assertSwapLeavesNoEmptyFrame(sealedAt);
    assertThat(delivered).hasValue(1);
    assertThat(stage.heard(Sounds.ENTITY_ITEM_PICKUP)).extracting(StatueStage.Heard::tick).containsExactly(deliveredAt);
    assertThat(deliveredAt).isBetween(sealedAt + PackBeats.SETTLE, sealedAt + PackBeats.SETTLE + 30);
    DisplayRef cube = stage.displays.get(5);
    assertThat(StatueStage.visible(stage.standsAt(cube, deliveredAt))).isFalse();
    double nearest = stage.poses.get(cube).stream().filter((StatueStage.Pose pose) -> pose.tick() <= deliveredAt)
        .mapToDouble((StatueStage.Pose pose) -> pose.pose().translation().z()).max().orElse(0D);
    assertThat(nearest).as("the cube flies toward the owner standing four blocks south").isGreaterThan(3D);
    assertEverythingRemoved();
  }

  @Test
  void theCarriedCubeNeverLooksLargerThanItStoodKeepsItsFaceAndStopsShortOfTheOwnersEyes() {
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.instant(), PackRite.Ending.CARRY);
      show.start();
      show.commit();
      sealed(show);
      show.packed(this::deliver);
      stage.runUntil(300);
    });

    Vec3 eyes = new Vec3(0D, 1.6D, 4D);
    double standing = 1D / eyes.subtract(new Vec3(0D, 0.5D, 0D)).length();
    DisplayRef cube = stage.displays.get(5);
    int lifted = PackBeats.instant().swap() + PackBeats.SETTLE + 1;
    List<StatueStage.Pose> flight = stage.poses.get(cube).stream()
        .filter((StatueStage.Pose pose) -> pose.tick() > lifted && pose.tick() <= deliveredAt).toList();
    assertThat(flight).hasSizeGreaterThan(PackBeats.LIFT + PackBeats.ARC - 2);
    Quat facing = flight.getFirst().pose().leftRotation();
    for (StatueStage.Pose pose : flight) {
      double size = pose.pose().scale().x();
      assertThat(size / eyes.subtract(centre(pose.pose())).length()).as("on-screen size at tick %s", pose.tick())
          .isLessThanOrEqualTo(standing);
      assertThat(pose.pose().leftRotation()).isEqualTo(facing);
    }
    Vec3 last = centre(flight.getLast().pose());
    assertThat(flight.get(flight.size() - 1 - PackRite.VANISH).pose().scale().x()).isCloseTo(PackRite.CARRIED, within(1.0E-6D));
    assertThat(StatueStage.visible(flight.getLast().pose())).isFalse();
    assertThat(eyes.subtract(last).length()).isBetween(0.6D, 0.8D);
    assertThat(last.z()).isLessThan(eyes.z());
    assertThat(delivered).hasValue(1);
    assertEverythingRemoved();
  }

  @Test
  void thePlateOnTheOwnersSideRisesFromTheGroundInsteadOfFlyingAtThem() {
    PackBeats beats = PackBeats.channelled(30);
    stage.run(FULL, () -> {
      PackShow show = open(beats, PackRite.Ending.CARRY);
      show.start();
      stage.runUntil(beats.landed(0));
    });

    List<StatueStage.Pose> rising = stage.poses.get(stage.displays.get(0));
    assertThat(rising).isNotEmpty();
    for (StatueStage.Pose pose : rising) {
      assertThat(pose.pose().translation().z()).isLessThanOrEqualTo(PackPlates.GATHER + 1.0E-6D);
    }
    assertThat(rising.stream().anyMatch((StatueStage.Pose pose) -> pose.pose().translation().y() < -0.1D)).isTrue();
    assertThat(stage.poses.get(stage.displays.get(2)).getFirst().pose().translation().z()).isLessThan(-1D);
  }

  @Test
  void theGatherPlatesNeverGrowOrShrinkAPartOnceItHasLanded() {
    PackBeats beats = PackBeats.channelled(30);
    stage.run(FULL, () -> {
      PackShow show = open(beats, PackRite.Ending.CARRY);
      show.start();
      show.commit();
      stage.runUntil(200);
    });

    for (int face = 0; face < 4; face++) {
      List<StatueStage.Pose> sent = stage.poses.get(stage.displays.get(face));
      double widest = 0D;
      for (StatueStage.Pose pose : sent) {
        if (pose.tick() > beats.landed(face) && pose.tick() < beats.swap()) {
          widest = Math.max(widest, pose.pose().scale().x());
          assertThat(pose.pose().scale().x()).isCloseTo(1D, within(1.0E-6D));
        }
        assertThat(pose.ease()).isIn(0, PackBeats.STEP);
      }
      assertThat(widest).isCloseTo(1D, within(1.0E-6D));
    }
  }

  @Test
  void stasisTwoAndThreeCloseAtOnceInTheShortenedBeats() {
    PackBeats beats = PackBeats.instant();
    stage.run(FULL, () -> {
      PackShow show = open(beats, PackRite.Ending.CARRY);
      show.start();
      show.commit();
      sealed(show);
      show.packed(this::deliver);
      stage.runUntil(300);
    });

    List<StatueStage.Heard> placed = stage.heard(IRON_PLACE);
    assertThat(placed).extracting(StatueStage.Heard::tick).containsExactly(
        beats.landed(0), beats.landed(1), beats.landed(2), beats.landed(3), beats.swap());
    assertThat(beats.swap()).isEqualTo(12);
    assertSwapLeavesNoEmptyFrame(beats.swap());
    assertThat(delivered).hasValue(1);
    assertEverythingRemoved();
  }

  @Test
  void aRecallDeliversAtOnceAndTheCubeRisesAwayAndShrinksOut() {
    int[] sealedAt = new int[1];
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.instant(), PackRite.Ending.RECALL);
      show.start();
      show.commit();
      sealed(show);
      sealedAt[0] = stage.now();
      show.packed(this::deliver);
      stage.runUntil(300);
    });

    assertThat(delivered).hasValue(1);
    assertThat(deliveredAt).isEqualTo(sealedAt[0]);
    assertThat(stage.heard(Sounds.ENTITY_ITEM_PICKUP)).extracting(StatueStage.Heard::tick).containsExactly(deliveredAt);
    DisplayRef cube = stage.displays.get(5);
    double highest = stage.poses.get(cube).stream().mapToDouble((StatueStage.Pose pose) -> pose.pose().translation().y()).max().orElse(0D);
    assertThat(highest).isGreaterThan(2.5D);
    StatueStage.Pose last = stage.poses.get(cube).getLast();
    assertThat(StatueStage.visible(last.pose())).isFalse();
    assertEverythingRemoved();
  }

  @Test
  void anAbortDuringTheGatherDropsThePlatesAndNeverHidesTheGolem() {
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.channelled(30), PackRite.Ending.CARRY);
      show.start();
      stage.runUntil(14);
      show.abort();
      assertThat(show.sealed()).isDone();
      stage.runUntil(300);
      show.packed(this::deliver);
    });

    assertThat(stage.heard(Sounds.BLOCK_AMETHYST_BLOCK_BREAK)).extracting(StatueStage.Heard::tick).containsExactly(14);
    assertThat(stage.heard(Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE)).isEmpty();
    verify(stage.golem, never()).setInvisible(true);
    assertThat(cube().size()).isZero();
    for (int face = 0; face < 4; face++) {
      DisplayRef plate = stage.displays.get(face);
      assertThat(StatueStage.visible(stage.standsAt(plate, 14 + PackPlates.ABORT_TICKS + 4 + PackBeats.STEP))).isFalse();
    }
    assertThat(delivered).hasValue(1);
    assertEverythingRemoved();
  }

  @Test
  void aSaveThatFailsAfterTheSlamOpensTheStatueAndGivesTheGolemBack() {
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.instant(), PackRite.Ending.CARRY);
      show.start();
      show.commit();
      stage.runUntil(20);
      show.failed();
      stage.runUntil(300);
    });

    InOrder golem = inOrder(stage.golem);
    golem.verify(stage.golem).setInvisible(true);
    golem.verify(stage.golem).setInvisible(false);
    assertThat(stage.heard(Sounds.BLOCK_AMETHYST_BLOCK_BREAK)).hasSize(1);
    int opened = stage.heard(Sounds.BLOCK_AMETHYST_BLOCK_BREAK).getFirst().tick();
    DisplayRef cube = stage.displays.get(5);
    assertThat(StatueStage.visible(stage.standsAt(cube, opened))).isFalse();
    assertThat(stage.anyShownAt(opened)).isTrue();
    assertThat(delivered).hasValue(0);
    assertEverythingRemoved();
  }

  @Test
  void anOwnerOfflineOrOutOfReachGetsTheItemAtOnceAndTheCubeRisesAway() {
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.instant(), PackRite.Ending.CARRY);
      show.start();
      show.commit();
      sealed(show);
      when(stage.player.isOnline()).thenReturn(false);
      show.packed(this::deliver);
      assertThat(delivered).hasValue(1);
      stage.runUntil(300);
    });

    assertThat(deliveredAt).isEqualTo(PackBeats.instant().swap());
    assertThat(stage.displays).hasSize(6);
    assertThat(delivered).hasValue(1);
    assertEverythingRemoved();
  }

  @Test
  void effectsTurnedOffPackBareAndDeliverAtOnce() {
    when(stage.owner.areParticlesEnabled()).thenReturn(false);
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.channelled(30), PackRite.Ending.CARRY);
      assertThat(show).isInstanceOf(BarePack.class);
      show.start();
      show.commit();
      assertThat(show.sealed()).isDone();
      show.packed(this::deliver);
    });

    assertThat(delivered).hasValue(1);
    assertThat(stage.displays).isEmpty();
  }

  @Test
  void aDegradedEffectsModeKeepsOnlyTheCrackAndThePickup() {
    stage.run(SIMPLE, () -> {
      PackShow show = open(PackBeats.instant(), PackRite.Ending.CARRY);
      assertThat(show).isInstanceOf(BarePack.class);
      show.start();
      show.commit();
      show.packed(this::deliver);
    });

    assertThat(delivered).hasValue(1);
    assertThat(stage.displays).isEmpty();
    assertThat(stage.heard(Sounds.ENTITY_ITEM_PICKUP)).hasSize(1);
  }

  @Test
  void aRigClosedUnderTheItemLeavesTheHandOverToTheGuardAndRemovesEveryPart() {
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.instant(), PackRite.Ending.CARRY);
      show.start();
      show.commit();
      sealed(show);
      show.packed(this::deliver);
      stage.runUntil(PackBeats.instant().swap() + PackBeats.SETTLE + 6);
      when(stage.world.isLoaded()).thenReturn(false);
      stage.runUntil(300);
    });

    assertThat(delivered.get()).isLessThanOrEqualTo(1);
    assertEverythingRemoved();
  }

  @Test
  void packedBeforeTheSlamStillDeliversOnce() {
    stage.run(FULL, () -> {
      PackShow show = open(PackBeats.channelled(30), PackRite.Ending.CARRY);
      show.start();
      stage.runUntil(10);
      show.commit();
      show.packed(this::deliver);
      stage.runUntil(300);
    });

    assertThat(delivered).hasValue(1);
    assertEverythingRemoved();
  }

  private void sealed(PackShow show) {
    for (int tick = stage.now(); tick < 100 && !show.sealed().toCompletableFuture().isDone(); tick++) {
      stage.runUntil(tick + 1);
    }
    assertThat(show.sealed()).isDone();
  }

  private PackShow open(PackBeats beats, PackRite.Ending ending) {
    return PackRite.open(stage.owner, stage.player, stage.golem, GolemBody.IRON, beats, ending);
  }

  private void deliver() {
    delivered.incrementAndGet();
    deliveredAt = stage.now();
  }

  private List<StatueStage.Pose> cube() {
    DisplayRef cube = stage.displays.get(5);
    return stage.poses.getOrDefault(cube, List.of()).stream().filter((StatueStage.Pose pose) -> StatueStage.visible(pose.pose())).toList();
  }



  /** The plates meet flush at the slam and the cube replaces them on that very tick, stamped a touch large until the squash. */
  private void assertSwapLeavesNoEmptyFrame(int sealedAt) {
    DisplayRef cube = stage.displays.get(5);
    assertThat(stage.firstShown(cube)).isEqualTo(sealedAt);
    Transform shown = stage.standsAt(cube, sealedAt);
    assertThat(shown.scale()).isEqualTo(PackRite.STAMPED);
    StatueStage.Pose squashing = stage.poses.get(cube).stream().filter((StatueStage.Pose pose) -> pose.tick() > sealedAt)
        .findFirst().orElseThrow();
    assertThat(squashing.tick()).isEqualTo(sealedAt + PackBeats.STEP);
    assertThat(squashing.pose().scale().y()).isLessThan(PackRite.STAMPED.y());
    for (int face = 0; face < 4; face++) {
      DisplayRef plate = stage.displays.get(face);
      assertThat(StatueStage.visible(stage.standsAt(plate, sealedAt - 1))).isTrue();
      assertThat(StatueStage.visible(stage.standsAt(plate, sealedAt))).isFalse();
      StatueStage.Pose slammed = stage.poses.get(plate).stream().filter((StatueStage.Pose pose) -> pose.tick() < sealedAt)
          .reduce((StatueStage.Pose first, StatueStage.Pose second) -> second).orElseThrow();
      assertThat(slammed.pose()).isEqualTo(PackPlates.side(face, new PackPlates.Slab(PackPlates.FACE, 0D, 0D, 0D, 1D)));
    }
    for (int tick = sealedAt - 4; tick < deliveredAt; tick++) {
      assertThat(stage.anyShownAt(tick)).as("something shows at tick %s", tick).isTrue();
    }
  }

  private static Vec3 centre(Transform pose) {
    Vec3 half = pose.scale().multiply(0.5D);
    return pose.translation().add(DisplayRig.rotate(pose.leftRotation(), half));
  }

  private void assertEverythingRemoved() {
    assertThat(stage.displays).isNotEmpty();
    for (DisplayRef display : stage.displays) {
      verify(display).remove();
    }
  }
}
