package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.TamingStableHand;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import org.mockito.MockedStatic;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Taming leading Architect, second ability: pen-bred animals get a stronger bias. */
class PenBreedingTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillArchitect.class, "architect", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aFoalBredInsideYourPenGetsAnExtraBias() {
    pets.learn(1);
    pets.original("taming", TamingStableHand.class, 1);
    pen();
    try (MockedStatic<Mutations> placed = mockStatic(Mutations.class, CALLS_REAL_METHODS)) {
      placed.when(() -> Mutations.farmed(any(BlockRef.class)))
          .thenAnswer(call -> call.getArgument(0, BlockRef.class).type().path().endsWith("_fence"));
      PetMob foal = breed();

      pets.bench.advance(3);

      assertThat(foal.modifier(Attributes.MOVEMENT_SPEED, Id.adapt("signature-pen-breeding-speed"))).isNotNull();
    }
  }

  @Test
  void aFoalBredInTheOpenGetsNoExtra() {
    pets.learn(3);
    pets.original("taming", TamingStableHand.class, 1);
    PetMob foal = breed();

    pets.bench.advance(3);

    assertThat(foal.modifier(Attributes.MOVEMENT_SPEED, Id.adapt("signature-pen-breeding-speed"))).isNull();
  }

  private void pen() {
    for (BlockPos pos : new BlockPos[]{new BlockPos(9, 61, 0), new BlockPos(1, 61, 0), new BlockPos(5, 61, 4), new BlockPos(5, 61, -4)}) {
      pets.bench.world.set(pos, FakeBlockState.of("oak_fence"));
    }
  }

  private PetMob breed() {
    PetMob mother = pets.animal("horse", 5.5D, 0.5D);
    PetMob father = pets.animal("horse", 5.5D, 1.5D);
    PetMob foal = pets.animal("horse", 5.5D, 0.5D);
    foal.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.2D);
    pets.bench.adapt.post(new EntityBreedEvent(foal, mother, father, pets.player, FakeItem.of("golden_carrot"), 1));
    return foal;
  }
}
