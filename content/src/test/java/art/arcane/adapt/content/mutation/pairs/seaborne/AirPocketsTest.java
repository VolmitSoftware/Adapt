package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Herbalism, third ability: Air Pockets gives back air for sea plants cut underwater. */
class AirPocketsTest {

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aFullLungDoesNotBankMoreBreath() {
    sea.ability(AbilitySlot.THIRD, 3, AirPockets.class);
    sea.inWater(true);
    sea.bench.player.setRemainingAir(sea.bench.player.maximumAir());
    sea.bench.breakBlock(plant("seagrass"));
    assertThat(sea.bench.player.hasEffect(Id.minecraft("water_breathing"))).isFalse();
  }

  @Test
  void cuttingSeagrassUnderwaterGivesBackThreeBubblesAtTheFirstLevel() {
    sea.ability(AbilitySlot.THIRD, 1, AirPockets.class);
    sea.inWater(true);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("seagrass"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(190);
  }

  @Test
  void theTopLevelFillsTheAirBarAndKeepsItFullForFifteenSeconds() {
    sea.ability(AbilitySlot.THIRD, 3, AirPockets.class);
    sea.inWater(true);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("kelp_plant"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(sea.bench.player.maximumAir());
    assertThat(sea.bench.player.effect(Id.minecraft("water_breathing")).durationTicks()).isEqualTo(300);
  }

  @Test
  void cuttingOnDryLandGivesNoAir() {
    sea.ability(AbilitySlot.THIRD, 3, AirPockets.class);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("seagrass"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(100);
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNoAir() {
    sea.mutateOnly();
    sea.inWater(true);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("seagrass"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(100);
  }

  @Test
  void theBubblesRiseFromTheCutPlantTowardTheDiver() {
    sea.ability(AbilitySlot.THIRD, 2, AirPockets.class);
    sea.inWater(true);
    sea.bench.player.setRemainingAir(100);

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      sea.bench.breakBlock(plant("seagrass"));

      SeaborneCueSpy.Sent rise = spy.named("air_rise").getFirst();
      assertThat(rise.at().position()).isEqualTo(new Vec3(1.5D, SignatureBench.Y + 0.5D, 0.5D));
      assertThat(rise.args().entity("target", null)).isEqualTo(sea.bench.player.uuid());
      assertThat(rise.args().integer("count", 0)).isEqualTo(6);
    }
  }

  private BlockRef plant(String type) {
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of(type));
    return sea.bench.world.blockAt(pos);
  }
}
