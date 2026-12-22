package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeLoot;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Discovery, second ability: Long Look reveals what lies around a thrown axe's landing. */
class LongLookTest {
  private static final int Y = (int) SignatureBench.Y;
  private static final Id TABLE = Id.minecraft("chests/abandoned_mineshaft");

  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private FakeLoot loot;
  private final List<Mark> outlines = new CopyOnWriteArrayList<>();
  private final List<Mark> boxes = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillDiscovery.class));
    bench = axes.bench;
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
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    loot.close();
    axes.close();
  }

  @Test
  void mobsAndUnopenedLootAroundTheLandingShowForTheThrowerAlone() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 20.5D);
    bench.world.set(4, Y, 14, "chest");
    loot.container(bench.world.blockAt(4, Y, 14), TABLE);
    bench.world.set(0, Y, 18, "spawner");
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_LONG_LOOK);

    throwAndLand();

    assertThat(outlines).extracting(Mark::entity).contains(zombie.uuid());
    assertThat(boxes).extracting((Mark mark) -> mark.at().blockX() + ":" + mark.at().blockZ()).contains("4:14", "0:18");
    assertThat(outlines).allSatisfy((Mark mark) -> assertThat(mark.viewer()).isEqualTo(bench.player.uuid()));
    assertThat(boxes).allSatisfy((Mark mark) -> assertThat(mark.viewer()).isEqualTo(bench.player.uuid()));
    assertThat(outlines).allSatisfy((Mark mark) -> assertThat(mark.ticks()).isLessThanOrEqualTo(200));
    assertThat(cues).hasSize(1);
  }

  @Test
  void playersAreNeverOutlined() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, 12.5D);

    throwAndLand();

    assertThat(outlines).extracting(Mark::entity).doesNotContain(rival.uuid(), bench.player.uuid());
  }

  @Test
  void openedAndPlacedContainersAreNotShown() {
    learn(1);
    bench.world.set(-4, Y, 12, "chest");
    bench.world.set(3, Y, 10, "barrel");

    throwAndLand();

    assertThat(boxes).isEmpty();
  }

  @Test
  void theRadiusGrowsWithTheLevel() {
    LongLook look = learn(1);
    FakeLiving far = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 32.5D);

    throwAndLand();
    assertThat(outlines).extracting(Mark::entity).doesNotContain(far.uuid());

    assertThat(look.radius(1)).isEqualTo(16D);
    assertThat(look.radius(2)).isEqualTo(24D);
    assertThat(look.radius(3)).isEqualTo(32D);
    assertThat(look.cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(look.cooldownMillis(3)).isEqualTo(12_000L);
  }

  @Test
  void aSecondLandingWithinTheCooldownShowsNothing() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 20.5D);
    throwAndLand();
    long first = outlines.stream().filter((Mark mark) -> mark.entity().equals(zombie.uuid())).count();
    PairAbility.owned(Worldsplitter.ID, Worldsplitter.class).clearCooldown(bench.player);
    bench.advance(40);

    throwAndLand();

    assertThat(first).isEqualTo(1L);
    assertThat(outlines.stream().filter((Mark mark) -> mark.entity().equals(zombie.uuid())).count()).isEqualTo(1L);
  }

  @Test
  void theSixthSenseVisitGivesNoDiscoveryXp() {
    learn(1);
    axes.learn("discovery", DiscoverySixthSense.ID, DiscoverySixthSense.class, 1);
    double before = bench.profile.getData().getSkillLine("discovery").getXp();

    throwAndLand();
    bench.advance(40);

    assertThat(bench.profile.getData().getSkillLine("discovery").getXp()).isEqualTo(before);
  }

  private LongLook learn(int level) {
    bench.ability("axes", "discovery", AbilitySlot.SECOND, level);
    bench.upgrade("axes", Worldsplitter.class, 1);
    return bench.handler("axes", "discovery", AbilitySlot.SECOND, LongLook.class);
  }

  /** Throws with Worldsplitter and lands the axe on the ground 12 blocks ahead, then lets the outlines spread. */
  private void throwAndLand() {
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    ProjectileRef axe = axes.worldsplitterThrow();
    assertThat(axe).isNotNull();
    axe.teleport(new Loc(bench.world, 0.5D, SignatureBench.Y, 12.5D), TeleportCause.PLUGIN);
    bench.adapt.post(new ProjectileHitEvent(axe, null, bench.world.blockAt(0, Y - 1, 12), BlockFace.UP));
    bench.advance(12);
  }

  private record Mark(UUID viewer, UUID entity, Loc at, int ticks) {
  }
}
