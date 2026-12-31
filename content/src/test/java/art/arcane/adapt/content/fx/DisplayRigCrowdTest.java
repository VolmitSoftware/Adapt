package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.testkit.FakeDisplay;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A hundred players round large rigs: an aesthetic one is shown to its causing player and the nearest others, fewer
 * while more rigs are live. Functional and small rigs are shown to everyone, and a small group sees every rig.
 */
class DisplayRigCrowdTest {
  private static final int CROWD = 100;
  private static final int RING = 28;
  private static final int BUSY = 12;
  private static final int GROUP = 30;
  private static final int SMALL_GROUP = 16;
  /** A clockwork double in full armour: torso, clock, four pieces and the weapon. */
  private static final int BODY = 7;
  private static final int LARGEST = 48;
  private static final int LIVE = 96;
  private static final int PART_VIEWS = 12_000;
  private static final int LIFETIME = 200;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ContentComponent owner;
  private final List<FakePlayer> crowd = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillKinetics.class));
    // Rigs an earlier test class left open would take part of the shared budget.
    DisplayRig.closeAll();
    bench.world.spawnDisplays();
    owner = bench.registry.getSkill("kinetics");
    for (int index = 1; index < CROWD; index++) {
      crowd.add(bench.platform.player("Crowd" + index, 1D + (index * 0.4D), SignatureBench.Y, 0D));
    }
  }

  @AfterEach
  void stop() {
    DisplayRig.closeAll();
    bench.close();
  }

  @Test
  void aLargeRigIsShownToTheNearestPartOfACrowdAndToAWholeGroup() {
    List<PlayerRef> watchers = watchers(show(FxKind.AESTHETIC, RING));

    assertThat(watchers).hasSizeBetween(GROUP, CROWD / 2).contains(bench.player).containsAll(crowd.subList(0, GROUP - 1));
  }

  @Test
  void playersComingAndGoingBetweenRevealsDoNotAddViewers() {
    DisplayRig rig = open(FxKind.AESTHETIC, bench.player);
    for (int part = 0; part < RING; part++) {
      rig.block(Id.minecraft("stone"), Transform.IDENTITY, null);
    }
    rig.reveal();
    bench.advance(1);
    List<PlayerRef> first = watchers(bench.world.displays());

    for (PlayerRef watcher : first) {
      ((FakePlayer) watcher).teleport(new Loc(bench.world, 500D, SignatureBench.Y, 0D), TeleportCause.PLUGIN);
    }
    rig.reveal();
    bench.advance(1);

    assertThat(watchers(bench.world.displays())).containsExactlyElementsOf(first);
  }

  @Test
  void busyAestheticRigsShrinkToTheNearestPlayersAndTheCausingOne() {
    FakePlayer cause = crowd.getLast();
    List<List<PlayerRef>> seen = new ArrayList<>();
    for (int rig = 0; rig < BUSY; rig++) {
      seen.add(watchers(show(FxKind.AESTHETIC, RING, cause)));
    }

    List<PlayerRef> last = seen.getLast();
    assertThat(last).hasSizeBetween(SMALL_GROUP, seen.getFirst().size() - 1).contains(cause, bench.player, crowd.getFirst());
    assertThat(last).containsAll(crowd.subList(0, last.size() - 2));
    assertThat(seen.stream().mapToInt((List<PlayerRef> watchers) -> watchers.size() * RING).sum()).isLessThan(PART_VIEWS);
  }

  @Test
  void functionalAndSmallRigsStillReachEveryoneWhileOthersAreBusy() {
    for (int rig = 0; rig < BUSY; rig++) {
      show(FxKind.AESTHETIC, RING);
    }

    assertThat(watchers(show(FxKind.FUNCTIONAL, RING))).hasSize(CROWD);
    assertThat(watchers(show(FxKind.AESTHETIC, 1))).hasSize(CROWD);
    assertThat(watchers(show(FxKind.AESTHETIC, BODY))).hasSize(CROWD);
  }

  @Test
  void aSmallGroupElsewhereSeesAWholeRigWhileACrowdIsBusy() {
    for (int rig = 0; rig < BUSY * 2; rig++) {
      show(FxKind.FUNCTIONAL, RING);
    }
    Loc elsewhere = new Loc(bench.world, 500D, SignatureBench.Y, 0D);
    List<FakePlayer> group = crowd.subList(0, SMALL_GROUP);
    for (FakePlayer member : group) {
      member.teleport(elsewhere, TeleportCause.PLUGIN);
    }

    assertThat(watchers(show(FxKind.AESTHETIC, LARGEST, group.getFirst(), elsewhere)))
        .containsExactlyInAnyOrderElementsOf(group);
  }

  @Test
  void aClosedRigGivesItsPartViewsBack() {
    int first = watchers(show(FxKind.AESTHETIC, RING)).size();
    for (int rig = 1; rig < BUSY; rig++) {
      show(FxKind.AESTHETIC, RING);
    }

    DisplayRig.closeAll();

    assertThat(watchers(show(FxKind.AESTHETIC, RING))).hasSize(first);
  }

  @Test
  void aestheticRigsMayFillTheWholeLiveLimit() {
    for (int rig = 0; rig < LIVE; rig++) {
      assertThat(open(FxKind.AESTHETIC, bench.player)).isNotNull();
    }

    assertThat(open(FxKind.AESTHETIC, bench.player)).isNull();
  }

  private List<FakeDisplay> show(FxKind kind, int parts) {
    return show(kind, parts, bench.player);
  }

  private List<FakeDisplay> show(FxKind kind, int parts, PlayerRef cause) {
    return show(kind, parts, cause, new Loc(bench.world, 0D, SignatureBench.Y, 0D));
  }

  /** The displays of a new rig of {@code parts} parts at {@code at}, shown. */
  private List<FakeDisplay> show(FxKind kind, int parts, PlayerRef cause, Loc at) {
    int before = bench.world.displays().size();
    DisplayRig rig = open(kind, cause, at);
    for (int part = 0; part < parts; part++) {
      rig.block(Id.minecraft("stone"), Transform.IDENTITY, null);
    }
    rig.reveal();
    bench.advance(1);
    List<FakeDisplay> displays = bench.world.displays();
    return displays.subList(before, displays.size());
  }

  private DisplayRig open(FxKind kind, PlayerRef cause) {
    return open(kind, cause, new Loc(bench.world, 0D, SignatureBench.Y, 0D));
  }

  private DisplayRig open(FxKind kind, PlayerRef cause, Loc at) {
    return DisplayRig.open(owner, at, 48D, LIFETIME, kind, cause, (PlayerRef viewer) -> true);
  }

  /** The players every one of {@code displays} is shown to. */
  private List<PlayerRef> watchers(List<FakeDisplay> displays) {
    assertThat(displays).isNotEmpty();
    List<PlayerRef> watchers = new ArrayList<>();
    for (PlayerRef player : bench.world.players()) {
      if (displays.stream().allMatch((FakeDisplay display) -> display.shownTo(player))) {
        watchers.add(player);
      }
    }
    return watchers;
  }
}
