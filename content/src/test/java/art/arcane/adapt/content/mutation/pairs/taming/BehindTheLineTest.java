package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Blocking, third ability: saved pets land behind you. */
class BehindTheLineTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBlocking.class, "blocking", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aSavedPetLandsBehindYouAndHealsWhileYouBlock() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    ground();
    pets.player.moveTo(new Loc(pets.bench.world, 0.5D, 61D, 0.5D, -90F, 0F));
    pets.player.setHandRaised(true);
    pets.player.setActiveItem(FakeItem.of("shield"));

    PetMob wolf = savedWolf();
    pets.bench.advance(5);

    assertThat(wolf.location().x()).isLessThan(0D);
    assertThat(wolf.health()).isEqualTo(5D);
  }

  @Test
  void withoutBlockingTheSavedPetOnlyMoves() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    ground();
    pets.player.moveTo(new Loc(pets.bench.world, 0.5D, 61D, 0.5D, -90F, 0F));

    PetMob wolf = savedWolf();
    pets.bench.advance(5);

    assertThat(wolf.location().x()).isLessThan(0D);
    assertThat(wolf.health()).isEqualTo(1D);
  }

  private void ground() {
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        pets.bench.world.set(new BlockPos(x, 60, z), FakeBlockState.of("stone"));
      }
    }
  }

  private PetMob savedWolf() {
    PetMob wolf = pets.wolf(5.5D, 0.5D);
    wolf.setHealth(2D);
    pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
    return wolf;
  }
}
