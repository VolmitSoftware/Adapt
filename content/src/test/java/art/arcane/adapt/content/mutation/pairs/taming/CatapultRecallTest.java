package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Kinetics, second ability: recalled pets land with a Windburst. */
class CatapultRecallTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillKinetics.class, "kinetics", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aRecalledPetLandsWithAWindburst() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("kinetics", Comet.class, 1);
    PetMob wolf = pets.wolf(12.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 2.5D, 0.5D);

    recall();

    assertThat(wolf.location().distance(pets.player.location())).isLessThan(4D);
    assertThat(zombie.velocity().x()).isPositive();
  }

  @Test
  void withoutTheAbilityNothingBursts() {
    pets.mutateOnly();
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("kinetics", Comet.class, 1);
    pets.wolf(12.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 2.5D, 0.5D);

    recall();

    assertThat(zombie.velocity().x()).isZero();
  }

  private void recall() {
    pets.player.holding(pets.whistle());
    pets.player.setSneaking(true);
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        pets.player.inventory().mainHand(), null, BlockFace.UP, new Vec3(0D, 0D, 0D), UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
