package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Pickaxe, second ability: your wolf warns you of creepers while you mine. */
class CaveWarningTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillPickaxes.class, "pickaxe", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void whileMiningANearCreeperSetsYourWolfGrowling() {
    pets.learn(1);
    pets.wolf(1.5D, 0.5D);
    pets.enemy("creeper", 6.5D, 0.5D);
    mine();

    pets.handler(CaveWarning.class).onTick();
    pets.bench.advance(2);

    assertThat(pets.player.heardSounds()).isNotEmpty();
  }

  @Test
  void withoutMiningNothingWarns() {
    pets.learn(3);
    pets.wolf(1.5D, 0.5D);
    pets.enemy("creeper", 6.5D, 0.5D);

    pets.handler(CaveWarning.class).onTick();
    pets.bench.advance(2);

    assertThat(pets.player.heardSounds()).isEmpty();
  }

  @Test
  void aCreeperOutOfRangeIsIgnored() {
    pets.learn(1);
    pets.wolf(1.5D, 0.5D);
    pets.enemy("creeper", 14.5D, 0.5D);
    mine();

    pets.handler(CaveWarning.class).onTick();
    pets.bench.advance(2);

    assertThat(pets.player.heardSounds()).isEmpty();
  }

  private void mine() {
    pets.player.holding(FakeItem.of("iron_pickaxe"));
    pets.bench.world.set(new BlockPos(0, 60, 1), FakeBlockState.of("stone"));
    pets.bench.breakBlock(pets.bench.world.blockAt(0, 60, 1));
  }
}
