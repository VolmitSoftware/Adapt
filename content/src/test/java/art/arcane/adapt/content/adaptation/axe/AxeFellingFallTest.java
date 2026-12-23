package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Trees felled on a server with no client ports: the tree topples as displays and its drops land where it fell. */
class AxeFellingFallTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");
  private static final Vec3 AWAY = new Vec3(1D, 0D, 1D).normalize();

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Feller", 0.5D, 61D, 0.5D);
    FakeItem axe = FakeItem.tool("iron_axe", 250);
    axe.setUnbreakable(true);
    player.holding(axe);
    adapt = TestAdapt.start(platform, List.of(SkillAxes.class, SkillSwords.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aFelledTreeTopplesWithItsCanopyAndDropsWhereItLands() {
    learn(AxeWoodVeinminer.ID, 1);
    plantTree();
    Adaptation<?> owner = registry.getAdaptation(AxeWoodVeinminer.ID);
    BlockRef origin = world.blockAt(3, 61, 3);
    world.set(3, 61, 3, "air");
    Set<BlockRef> logs = AxeFelling.scanWood(owner, player, world.blockAt(3, 62, 3), 8, 32);
    Set<BlockRef> leaves = AxeFelling.floodFoliage(owner, player, world.blockAt(3, 67, 3), 4, 64);

    AxeFelling.fell(owner, player, origin, OAK_LOG, logs, Map.of(OAK_LEAVES, leaves));

    assertThat(world.blockDisplays()).hasSize(logs.size() + leaves.size());
    assertThat(world.blockDisplays()).anyMatch((FakeWorld.DisplayRequest request) -> request.block().type().equals(OAK_LEAVES));
    assertThat(world.blockAt(3, 66, 3).isAir()).isTrue();
    assertThat(world.blockAt(3, 67, 3).isAir()).isTrue();
    assertThat(world.items()).isEmpty();

    platform.scheduler().advance(AxeTopple.FALL_TICKS + AxeTopple.APART_TICKS + 4);

    assertThat(AxeTopple.live()).isZero();
    List<FakeItemEntity> drops = world.items();
    assertThat(drops).hasSize(logs.size() + leaves.size());
    assertThat(drops).allMatch((FakeItemEntity drop) -> along(drop) > 0D);
    assertThat(drops.stream().mapToDouble(AxeFellingFallTest::along).max().orElse(0D)).isGreaterThan(4D);
  }

  @Test
  void axeChopsTopLogFallsAwayOnAPlainServer() {
    learn(AxeChop.ID, 1);
    for (int y = 61; y <= 64; y++) {
      world.set(3, y, 3, "oak_log");
    }
    Adaptation<?> owner = registry.getAdaptation(AxeChop.ID);

    assertThat(AxeFelling.chopTop(owner, world.blockAt(3, 61, 3), 8, player)).isTrue();

    assertThat(world.blockDisplays()).singleElement()
        .satisfies((FakeWorld.DisplayRequest request) -> assertThat(request.block().type()).isEqualTo(OAK_LOG));
    platform.scheduler().advance(AxeTopple.FALL_TICKS + AxeTopple.APART_TICKS + 4);
    assertThat(world.items()).singleElement().satisfies((FakeItemEntity drop) -> assertThat(along(drop)).isGreaterThan(0.6D));
  }

  @Test
  void theFallingPiecesTakeTheLightWhereTheFellerStands() {
    BlockRef shaded = mock(BlockRef.class);
    when(shaded.lightLevel()).thenReturn(12);
    when(shaded.skyLight()).thenReturn(12);
    BlockRef torchlit = mock(BlockRef.class);
    when(torchlit.lightLevel()).thenReturn(14);
    when(torchlit.skyLight()).thenReturn(4);

    assertThat(AxeTopple.light(shaded)).isEqualTo(new Brightness(0, 12));
    assertThat(AxeTopple.light(torchlit)).isEqualTo(new Brightness(14, 4));
  }

  @Test
  void aTrunkTwoBlocksThickFallsFlat() {
    learn(AxeWoodVeinminer.ID, 1);
    for (int x = 0; x <= 5; x++) {
      for (int y = 61; y <= 68; y++) {
        for (int z = 3; z <= 4; z++) {
          world.set(x, y, z, x < 2 ? "oak_log" : "air");
        }
      }
    }
    Adaptation<?> owner = registry.getAdaptation(AxeWoodVeinminer.ID);
    BlockRef origin = world.blockAt(0, 61, 3);
    world.set(0, 61, 3, "air");
    Set<BlockRef> logs = AxeFelling.scanWood(owner, player, world.blockAt(0, 62, 3), 8, 64);

    AxeFelling.fell(owner, player, origin, OAK_LOG, logs, Map.of());
    platform.scheduler().advance(AxeTopple.FALL_TICKS + AxeTopple.APART_TICKS + 4);

    assertThat(world.items()).hasSize(logs.size());
    assertThat(world.items()).allMatch((FakeItemEntity drop) -> drop.location().y() < 63.1D);
    assertThat(world.items().stream().mapToDouble((FakeItemEntity drop) -> drop.location().z()).max().orElse(0D))
        .isGreaterThan(11D);
  }

  @Test
  void aTimberfallFellRaisesNoColumnOverTheStump() {
    mutate();
    learnTimberfall(3);
    plantTree();
    player.setSneaking(true);

    adapt.post(new BlockBreakEvent(player, world.blockAt(3, 61, 3), true, 0));
    world.set(3, 61, 3, "air");
    platform.scheduler().advance(AxeTopple.FALL_TICKS + AxeTopple.APART_TICKS + 4);

    assertThat(world.blockAt(3, 64, 3).isAir()).isTrue();
    assertThat(world.blockDisplays()).isNotEmpty();
    List<RecordingFx.Particle> overStump = platform.fx().particles().stream()
        .filter((RecordingFx.Particle particle) -> Math.abs(particle.x() - 3.5D) < 0.6D && Math.abs(particle.z() - 3.5D) < 0.6D
            && particle.y() > 62.5D)
        .toList();
    assertThat(overStump).extracting((RecordingFx.Particle particle) -> particle.spec().type())
        .doesNotContain(Id.minecraft("block"));
  }

  @Test
  void timberfallAbsorptionComesFromBarkHideKeptAfterMutatingAxes() {
    mutate();
    learnTimberfall(3);
    plantTree();
    player.setSneaking(true);
    AxeBarkHide bark = (AxeBarkHide) registry.getAdaptation(AxeBarkHide.ID);
    int kept = bark.getActiveLevel(player);

    adapt.post(new BlockBreakEvent(player, world.blockAt(3, 61, 3), true, 0));
    world.set(3, 61, 3, "air");
    platform.scheduler().advance(AxeTopple.FALL_TICKS + AxeTopple.APART_TICKS + 4);

    assertThat(profile.getData().getSkillLine("axes").getAdaptationLevel(AxeBarkHide.ID.toString())).isZero();
    assertThat(kept).isPositive();
    assertThat(player.absorption()).isEqualTo(AxeBarkHide.absorptionPoints(bark.getAbsorptionCap(kept)));
  }

  private static double along(FakeItemEntity drop) {
    Vec3 at = drop.location().position();
    return (at.x() - 3.5D) * AWAY.x() + (at.z() - 3.5D) * AWAY.z();
  }

  private void plantTree() {
    for (int y = 61; y <= 66; y++) {
      world.set(3, y, 3, "oak_log");
    }
    for (int x = 2; x <= 4; x++) {
      for (int z = 2; z <= 4; z++) {
        world.set(x, 67, z, "oak_leaves");
        if (x != 3 || z != 3) {
          world.set(x, 66, z, "oak_leaves");
        }
      }
    }
  }

  private void learn(Id id, int level) {
    profile.getData().getSkillLine("axes").setAdaptation(registry.getAdaptation(id), level);
  }

  private void learnTimberfall(int level) {
    Timberfall timberfall = SkillHost.of(registry.getSkill("axes")).getUpgrades().stream()
        .filter(Timberfall.class::isInstance).map(Timberfall.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("axes").setAdaptation(timberfall, level);
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("axes", "swords")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(30) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("axes"), registry.getSkill("swords"), "Feller"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }
}
