package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Architect, first ability: the bonded mount lays a glass road over gaps, water and lava. */
class HoofedRoadTest {
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final int FLOOR = 60;

  @TempDir
  Path data;

  private PetBench pets;
  private FakeWorld world;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillArchitect.class, "architect", AbilitySlot.FIRST);
    world = pets.bench.world;
    for (int x = -4; x <= 0; x++) {
      for (int z = -2; z <= 2; z++) {
        world.set(x, FLOOR, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void swappingHandsOnTheBondedMountTogglesRoadModeAndKeepsTheHands() {
    PetMob horse = mounted(1, 0F);
    HoofedRoad road = pets.handler(HoofedRoad.class);

    PlayerSwapHandItemsEvent first = swap();
    assertThat(first.isCancelled()).isTrue();
    assertThat(road.roadOn(pets.player)).isTrue();

    swap();
    assertThat(road.roadOn(pets.player)).isFalse();
    assertThat(horse.passengers()).contains(pets.player);
  }

  @Test
  void aSwapOnFootIsLeftAlone() {
    pets.learn(1);
    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isFalse();
    assertThat(pets.handler(HoofedRoad.class).roadOn(pets.player)).isFalse();
  }

  @Test
  void roadModeOffLaysNothing() {
    groundBelowGap(FLOOR - 5);
    mounted(1, 0F);

    tick();

    assertThat(world.blockAt(1, FLOOR, 0).type()).isNotEqualTo(GLASS);
  }

  @Test
  void glassSetsOverTheGapAheadAndCostsTheBudget() {
    groundBelowGap(FLOOR - 5);
    mounted(1, 0F);
    swap();

    tick();

    assertThat(world.blockAt(1, FLOOR, 0).type()).isEqualTo(GLASS);
    assertThat(pets.handler(HoofedRoad.class).budget(pets.player)).isLessThan(64D);
  }

  @Test
  void aHorseTheRidersGameMovesLaysTheRoad() {
    groundBelowGap(FLOOR - 5);
    PetMob horse = mounted(1, 0F);
    horse.setVelocity(Vec3.ZERO);
    swap();
    tick();
    assertThat(world.blockAt(1, FLOOR, 0).type()).isNotEqualTo(GLASS);

    horse.moveTo(new Loc(world, 0.7D, FLOOR + 1D, 0.5D));
    tick();

    assertThat(world.blockAt(1, FLOOR, 0).type()).isEqualTo(GLASS);
  }

  @Test
  void glassStandsInWaterAndLavaAndTheFluidReturnsWhenItGoes() {
    groundBelowGap(FLOOR - 5);
    world.set(1, FLOOR, 0, "water");
    mounted(1, 0F);
    swap();

    tick();
    assertThat(world.blockAt(1, FLOOR, 0).type()).isEqualTo(GLASS);

    pets.bench.advance(201);
    assertThat(world.blockAt(1, FLOOR, 0).type()).isEqualTo(Id.minecraft("water"));

    world.set(1, FLOOR, 0, "lava");
    tick();
    assertThat(world.blockAt(1, FLOOR, 0).type()).isEqualTo(GLASS);
  }

  @Test
  void lookingUpRaisesTheRoadEveryTwoBlocks() {
    for (int x = 1; x <= 6; x++) {
      world.set(x, FLOOR, 0, "stone");
    }
    PetMob horse = mounted(1, -45F);
    horse.setOnGround(true);
    swap();
    tick();
    assertThat(world.blockAt(1, FLOOR + 1, 0).type()).isNotEqualTo(GLASS);

    for (double x = 1D; x <= 2.5D; x += 0.5D) {
      horse.moveTo(new Loc(world, x, FLOOR + 1D, 0.5D));
      tick();
    }

    assertThat(world.blockAt(3, FLOOR + 1, 0).type()).isEqualTo(GLASS);
  }

  @Test
  void lookingDownLaysNothing() {
    groundBelowGap(FLOOR - 5);
    mounted(1, 45F);
    swap();

    tick();

    assertThat(world.blockAt(1, FLOOR, 0).type()).isNotEqualTo(GLASS);
  }

  @Test
  void theRoadIsRefusedHigherThanTheLevelAllowsAndRisesWithLevel() {
    groundBelowGap(FLOOR - 12);
    mounted(1, 0F);
    swap();
    tick();
    assertThat(world.blockAt(1, FLOOR, 0).type()).isNotEqualTo(GLASS);

    pets.bench.kit.learn("taming", "architect", AbilitySlot.FIRST, 3);
    tick();
    assertThat(world.blockAt(1, FLOOR, 0).type()).isEqualTo(GLASS);
  }

  @Test
  void aWiderLevelLaysAWiderRow() {
    groundBelowGap(FLOOR - 5);
    mounted(3, 0F);
    swap();

    tick();

    assertThat(world.blockAt(1, FLOOR, 0).type()).isEqualTo(GLASS);
    assertThat(world.blockAt(1, FLOOR, 1).type()).isEqualTo(GLASS);
    assertThat(world.blockAt(1, FLOOR, -1).type()).isEqualTo(GLASS);
  }

  @Test
  void theBudgetRefillsOnRealGroundButNotOnTheRoad() throws InterruptedException {
    groundBelowGap(FLOOR - 5);
    PetMob horse = mounted(1, 0F);
    HoofedRoad road = pets.handler(HoofedRoad.class);
    swap();
    tick();
    double spent = road.budget(pets.player);
    assertThat(spent).isLessThan(64D);

    swap();
    horse.setOnGround(true);
    horse.moveTo(new Loc(world, 1.5D, FLOOR + 1D, 0.5D));
    Thread.sleep(250L);
    tick();
    assertThat(road.budget(pets.player)).isEqualTo(spent);

    horse.moveTo(new Loc(world, -1.5D, FLOOR + 1D, 0.5D));
    Thread.sleep(250L);
    tick();
    assertThat(road.budget(pets.player)).isGreaterThan(spent);
  }

  @Test
  void whereTheRiderMayNotBuildTheGapStaysOpen() {
    groundBelowGap(FLOOR - 5);
    mounted(1, 0F);
    swap();
    pets.bench.platform.protection().deny(true);

    tick();

    assertThat(world.blockAt(1, FLOOR, 0).type()).isNotEqualTo(GLASS);
  }

  private void groundBelowGap(int y) {
    for (int x = 1; x <= 6; x++) {
      for (int z = -2; z <= 2; z++) {
        world.set(new BlockPos(x, y, z), FakeBlockState.of("stone"));
      }
    }
  }

  /** The player on their bonded horse at the edge of the stone, galloping east and looking at {@code pitch}. */
  private PetMob mounted(int level, float pitch) {
    pets.learn(level);
    pets.upgrade("architect", Skyhook.class, 1);
    Alpha alpha = pets.upgrade("taming", Alpha.class, 1);
    PetMob horse = pets.pet("horse", 0.5D, 0.5D);
    horse.trait(EntityTrait.HORSE);
    horse.moveTo(new Loc(world, 0.5D, FLOOR + 1D, 0.5D));
    assertThat(alpha.bond(pets.player, horse)).isTrue();
    horse.addPassenger(pets.player);
    pets.player.moveTo(new Loc(world, 0.5D, FLOOR + 2D, 0.5D, -90F, pitch));
    horse.setVelocity(new Vec3(0.4D, 0D, 0D));
    horse.setOnGround(false);
    return horse;
  }

  private PlayerSwapHandItemsEvent swap() {
    return pets.bench.adapt.post(new PlayerSwapHandItemsEvent(pets.player, FakeItem.empty(), FakeItem.empty()));
  }

  private void tick() {
    pets.handler(HoofedRoad.class).onTick();
    pets.bench.advance(2);
  }
}
