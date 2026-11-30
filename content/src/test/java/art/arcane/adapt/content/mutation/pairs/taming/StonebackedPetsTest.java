package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Pickaxe, first ability: pets heal more on stone and resist deep down. */
class StonebackedPetsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillPickaxes.class, "pickaxe", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetHurtOnStoneHealsMore() {
    pets.learn(1);
    pets.upgrade("taming", Alpha.class, 1);
    pets.bench.world.set(new BlockPos(1, 60, 0), FakeBlockState.of("stone"));
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 2D);
    pets.bench.advance(3);

    assertThat(wolf.health()).isGreaterThan(10D);
  }

  @Test
  void aPetHitFromFullHealthHealsOnceTheHitHasLanded() {
    pets.learn(3);
    pets.upgrade("taming", Alpha.class, 1);
    pets.bench.world.set(new BlockPos(1, 60, 0), FakeBlockState.of("stone"));
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 8D);
    wolf.setHealth(12D);
    pets.bench.advance(3);

    assertThat(wolf.health()).isGreaterThan(12D);
  }

  @Test
  void atTheTopLevelDeepPetsResist() {
    pets.learn(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.moveTo(new Loc(pets.bench.world, 1.5D, 30D, 0.5D));
    pets.player.moveTo(new Loc(pets.bench.world, 0.5D, 30D, 0.5D));

    pets.handler(StonebackedPets.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.hasEffect(Id.minecraft("resistance"))).isTrue();
  }

  @Test
  void onGrassThePetHealsNoMore() {
    pets.learn(3);
    pets.upgrade("taming", Alpha.class, 1);
    pets.bench.world.set(new BlockPos(1, 60, 0), FakeBlockState.of("grass_block"));
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 2D);
    pets.bench.advance(3);

    assertThat(wolf.health()).isEqualTo(10D);
  }
}
