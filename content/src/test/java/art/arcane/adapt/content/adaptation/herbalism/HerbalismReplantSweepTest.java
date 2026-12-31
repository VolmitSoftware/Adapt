package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A replant swings the hoe, spreads ring by ring from the clicked crop, and leaves each seedling in view. */
class HerbalismReplantSweepTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final int CROP_Y = 61;
  private static final int CENTRE_X = 4;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Adaptation<?> replant;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.world().drops(WHEAT, List.of(new FakeItem(WHEAT, 1), new FakeItem(Id.minecraft("wheat_seeds"), 2)));
    player = platform.player("Farmer", 0.5D, 62D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    profile = adapt.join(player);
    replant = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("herbalism").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> candidate.getId().equals(HerbalismReplant.ID))
        .findFirst().orElseThrow();
    player.holding(FakeItem.tool("iron_hoe", 250));
    for (int x = CENTRE_X - 2; x <= CENTRE_X + 2; x++) {
      for (int z = -2; z <= 2; z++) {
        platform.world().set(new BlockPos(x, CROP_Y, z), FakeBlockState.of("wheat").with("age", "7"));
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aReplantSwingsTheHandHoldingTheHoe() {
    learn(1);

    click();

    assertThat(player.swings()).containsExactly(Hand.MAIN_HAND);
  }

  @Test
  void anOffHandHoeSwingsTheOffHand() {
    learn(1);
    player.holding(FakeItem.of("wheat_seeds"));
    player.inventory().setOffHand(FakeItem.tool("iron_hoe", 250));

    click();

    assertThat(player.swings()).containsExactly(Hand.OFF_HAND);
  }

  @Test
  void anAreaReplantSpreadsOutwardOneRingAtATime() {
    learn(3);
    int perRing = ((HerbalismReplant.Config) replant.getConfig()).sweepTicksPerRing;
    int before = platform.scheduler().regionTaskLocations().size();

    click();

    assertThat(platform.scheduler().regionTaskLocations()).hasSize(before + 2);
    assertThat(age(CENTRE_X, 0)).isZero();
    assertThat(age(CENTRE_X + 1, 1)).isEqualTo(7);
    assertThat(age(CENTRE_X + 2, -2)).isEqualTo(7);

    platform.scheduler().advance(perRing);
    assertThat(age(CENTRE_X + 1, 1)).isZero();
    assertThat(age(CENTRE_X - 1, 0)).isZero();
    assertThat(age(CENTRE_X + 2, -2)).isEqualTo(7);
    assertThat(age(CENTRE_X, 2)).isEqualTo(7);

    platform.scheduler().advance(perRing);
    assertThat(age(CENTRE_X + 2, -2)).isZero();
    assertThat(age(CENTRE_X, 2)).isZero();
  }

  @Test
  void onFoliaEachRingReachesBothChunksAndChecksTheCropWhenItRuns() {
    platform.scheduler().regionized(true);
    learn(3);
    int perRing = ((HerbalismReplant.Config) replant.getConfig()).sweepTicksPerRing;
    int before = platform.scheduler().regionTaskLocations().size();

    click();

    // The centre is z=0 and the sweep crosses the boundary into the chunk to the north.
    assertThat(platform.scheduler().regionTaskLocations()).hasSize(before + 4);
    BlockPos above = new BlockPos(CENTRE_X, CROP_Y + 2, 0);
    platform.world().set(above, FakeBlockState.of("wheat").with("age", "7"));
    platform.world().set(new BlockPos(CENTRE_X, CROP_Y, -2), FakeBlockState.of("wheat").with("age", "3"));
    platform.scheduler().advance(perRing);
    assertThat(age(CENTRE_X, -1)).isZero();
    assertThat(age(CENTRE_X, 1)).isZero();
    assertThat(platform.world().blockAt(above).state().age()).isEqualTo(7);
    platform.scheduler().advance(perRing);
    assertThat(age(CENTRE_X, -2)).isEqualTo(3);
    assertThat(age(CENTRE_X, 2)).isZero();
    assertThat(platform.world().blockAt(above).state().age()).isZero();
  }

  @Test
  void delayedRingsSkipHarvestIfThePlayerMovedToAnotherRegion() {
    platform.scheduler().regionized(true);
    learn(3);
    click();
    platform.scheduler().foreign(player);
    platform.scheduler().advance(6);
    assertThat(age(CENTRE_X, 0)).isZero();
    assertThat(age(CENTRE_X, -1)).isEqualTo(7);
    assertThat(age(CENTRE_X, 2)).isEqualTo(7);
    platform.host().quit(player);
  }

  @Test
  void dropsLandLowOnThePlayersSideOfTheSeedling() {
    learn(1);

    click();

    List<FakeItemEntity> drops = platform.world().items();
    assertThat(drops).isNotEmpty();
    for (FakeItemEntity drop : drops) {
      assertThat(drop.location().y()).isLessThan(CROP_Y + 0.3D);
      assertThat(drop.velocity().y()).isLessThanOrEqualTo(0.1D);
      assertThat(drop.velocity().x()).isNegative();
    }
  }

  @Test
  void theHarvestAccentsSitLowAndNoStandInPlantsCoverTheField() {
    learn(3);

    click();
    platform.scheduler().advance(20);

    List<RecordingFx.Particle> particles = platform.fx().particles();
    assertThat(particles).isNotEmpty();
    for (RecordingFx.Particle particle : particles) {
      assertThat(particle.y()).isLessThan(CROP_Y + 0.5D);
    }
    assertThat(platform.world().blockDisplays()).isEmpty();
  }

  private void learn(int level) {
    profile.getData().getSkillLine("herbalism").setAdaptation(replant, level);
  }

  private void click() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), platform.world().blockAt(CENTRE_X, CROP_Y, 0), null, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  private int age(int x, int z) {
    return platform.world().blockAt(x, CROP_Y, z).state().age();
  }
}
