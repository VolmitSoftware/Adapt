package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Herbalism, second ability: riding over ripe crops reaps them. */
class ReapingRideTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHerbalism.class, "herbalism", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void ripeWheatUnderYourMountIsReapedAndReplanted() {
    pets.learn(1);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    pets.bench.world.drops(Id.minecraft("wheat"), List.<ItemRef>of(FakeItem.of("wheat"), FakeItem.of("wheat_seeds")));
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "7"));

    assertThat(pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 1)).isEqualTo(1);

    assertThat(pets.bench.world.blockAt(0, 61, 0).state().age()).isZero();
  }

  @Test
  void aMountStandingOnFarmlandReapsTheWheatAroundItsLegs() {
    pets.learn(1);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    horse.moveTo(new Loc(pets.bench.world, 0.5D, 60.9375D, 0.5D));
    pets.bench.world.drops(Id.minecraft("wheat"), List.<ItemRef>of(FakeItem.of("wheat"), FakeItem.of("wheat_seeds")));
    pets.bench.world.set(new BlockPos(0, 60, 0), FakeBlockState.of("farmland"));
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "7"));

    assertThat(pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 1)).isEqualTo(1);

    assertThat(pets.bench.world.blockAt(0, 61, 0).state().age()).isZero();
  }

  @Test
  void theReplantTakesOneSeedFromTheHarvest() {
    pets.learn(1);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    pets.bench.world.drops(Id.minecraft("wheat"), List.<ItemRef>of(FakeItem.of("wheat"),
        new FakeItem(Id.minecraft("wheat_seeds"), 2)));
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "7"));

    pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 1);

    assertThat(pets.bench.world.blockAt(0, 61, 0).state().age()).isZero();
    assertThat(dropped("wheat_seeds")).isEqualTo(1);
    assertThat(dropped("wheat")).isEqualTo(1);
  }

  @Test
  void aHarvestWithoutASeedTakesOneFromTheInventory() {
    pets.learn(1);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    pets.bench.world.drops(Id.minecraft("wheat"), List.<ItemRef>of(FakeItem.of("wheat")));
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "7"));
    pets.player.inventory().setItem(9, new FakeItem(Id.minecraft("wheat_seeds"), 3));

    pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 1);

    assertThat(pets.bench.world.blockAt(0, 61, 0).state().age()).isZero();
    assertThat(pets.player.inventory().item(9).amount()).isEqualTo(2);
  }

  @Test
  void aHarvestWithNoSeedAnywhereLeavesTheGroundBare() {
    pets.learn(1);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    pets.bench.world.drops(Id.minecraft("wheat"), List.<ItemRef>of(FakeItem.of("wheat")));
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "7"));

    pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 1);

    assertThat(pets.bench.world.blockAt(0, 61, 0).type()).isEqualTo(Id.minecraft("air"));
    assertThat(dropped("wheat")).isEqualTo(1);
  }

  private int dropped(String type) {
    int count = 0;
    for (FakeItemEntity item : pets.bench.world.items()) {
      if (item.item().type().equals(Id.minecraft(type))) {
        count += item.item().amount();
      }
    }
    return count;
  }

  @Test
  void youngWheatIsLeftToGrow() {
    pets.learn(3);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "3"));

    assertThat(pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 3)).isZero();

    assertThat(pets.bench.world.blockAt(0, 61, 0).state().age()).isEqualTo(3);
  }

  private PetMob ride(String type) {
    PetMob mount = pets.pet(type, 0.5D, 0.5D);
    mount.addPassenger(pets.player);
    return mount;
  }
}
