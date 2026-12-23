package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Herbalism, first ability: Tall Grass hides a walking player in plant cover and sprouts grass. */
class TallGrassTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private TallGrass learn(int level) {
    bench.ability("stealth", "herbalism", AbilitySlot.FIRST, level);
    return bench.handler("stealth", "herbalism", AbilitySlot.FIRST, TallGrass.class);
  }

  private void cover() {
    bench.world.set(0, Y, 0, "short_grass");
  }

  private Id typeAt(int x, int z) {
    return bench.world.blockAt(x, Y, z).type();
  }

  /** Stands the player one block west of {@code x} on a grass block and steps onto it. */
  private void stepOnto(int x) {
    bench.world.set(x, Y - 1, 0, "grass_block");
    bench.player.moveTo(new Loc(bench.world, x - 0.5D, Y, 0.5D));
    PairTests.move(bench, 1D);
    bench.advance(2);
  }

  @Test
  void aWalkingPlayerInGrassIsUnseenByAMobWatchingFromThreeBlocks() {
    learn(1);
    cover();
    StealthPairMob watcher = PairTests.watcher(bench, 3D);
    assertThat(StealthKit.unseenBy(bench.player, watcher)).isTrue();
  }

  @Test
  void aMobAcrossTheFieldDoesNotPickAWalkerInGrassAsItsTarget() {
    learn(1);
    cover();

    assertThat(PairTests.target(bench, PairTests.watcher(bench, 7D), bench.player).isCancelled()).isTrue();
    assertThat(PairTests.target(bench, PairTests.watcher(bench, 1.5D), bench.player).isCancelled()).isFalse();
    bench.player.setSprinting(true);
    assertThat(PairTests.target(bench, PairTests.watcher(bench, 7D), bench.player).isCancelled()).isFalse();
  }

  @Test
  void sprintingBreaksTheVeil() {
    learn(1);
    cover();
    StealthPairMob watcher = PairTests.watcher(bench, 3D);
    bench.player.setSprinting(true);

    assertThat(StealthKit.unseenBy(bench.player, watcher)).isFalse();
  }

  @Test
  void aMobWithinTwoBlocksStillSeesYou() {
    learn(1);
    cover();
    StealthPairMob watcher = PairTests.watcher(bench, 1.5D);

    assertThat(StealthKit.unseenBy(bench.player, watcher)).isFalse();
  }

  @Test
  void withoutPlantsUnderFootNothingIsHidden() {
    learn(1);
    StealthPairMob watcher = PairTests.watcher(bench, 3D);

    assertThat(StealthKit.unseenBy(bench.player, watcher)).isFalse();
  }

  @Test
  void leavesAtTheFeetAreCoverToo() {
    learn(1);
    bench.world.set(0, Y, 0, "oak_leaves");
    StealthPairMob watcher = PairTests.watcher(bench, 3D);

    assertThat(StealthKit.unseenBy(bench.player, watcher)).isTrue();
  }

  @Test
  void theWatcherRangeIsTwoBlocksAtEveryLevel() {
    TallGrass grass = learn(3);

    assertThat(grass.getConfig().watcherRange).isEqualTo(2D);
    assertThat(grass.getConfig().sproutFromLevel).isEqualTo(2);
    assertThat(grass.getConfig().tallFromLevel).isEqualTo(3);
  }

  @Test
  void nothingSproutsAtTheFirstLevel() {
    learn(1);

    stepOnto(1);

    assertThat(typeAt(1, 0)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void aStepOntoBareGrassSproutsShortGrassFromTheSecondLevel() {
    learn(2);

    stepOnto(1);

    assertThat(typeAt(1, 0)).isEqualTo(Id.minecraft("short_grass"));
  }

  @Test
  void theTopLevelCanGrowTallGrassAndFerns() {
    TallGrass grass = learn(3);
    grass.getConfig().tallChance = 1D;

    stepOnto(1);

    assertThat(typeAt(1, 0)).isEqualTo(Id.minecraft("tall_grass"));
    assertThat(bench.world.blockAt(1, Y + 1, 0).type()).isEqualTo(Id.minecraft("tall_grass"));

    grass.getConfig().tallChance = 0D;
    grass.getConfig().fernChance = 1D;
    stepOnto(3);

    assertThat(typeAt(3, 0)).isEqualTo(Id.minecraft("fern"));
  }

  @Test
  void sprintingSproutsNothing() {
    learn(2);
    bench.player.setSprinting(true);

    stepOnto(1);

    assertThat(typeAt(1, 0)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void onlyNaturalGrassBlocksSprout() {
    learn(2);
    bench.world.set(1, Y - 1, 0, "dirt");
    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D));
    PairTests.move(bench, 1D);
    bench.advance(2);

    assertThat(typeAt(1, 0)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void nothingSproutsInAClaim() {
    learn(2);
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      stepOnto(1);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(typeAt(1, 0)).isEqualTo(Id.minecraft("air"));
  }

  /** A claim that refuses every block placement. */
  private record Claim() implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
