package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Seaborne, second ability: seagrass bonds turtles. */
class TideEmpathyTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillSeaborne.class, "seaborne", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void feedingTurtlesCanBondOneToYou() {
    pets.learn(3);
    PetMob turtle = pets.animal("turtle", 2.5D, 0.5D);
    for (int i = 0; i < 30 && BondedBeasts.owner(turtle) == null; i++) {
      feed(turtle, "seagrass");
    }

    assertThat(BondedBeasts.owner(turtle)).isEqualTo(pets.player.uuid());
  }

  @Test
  void theWrongFoodBondsNothing() {
    pets.learn(3);
    PetMob turtle = pets.animal("turtle", 2.5D, 0.5D);
    for (int i = 0; i < 10; i++) {
      feed(turtle, "wheat");
    }

    assertThat(BondedBeasts.owner(turtle)).isNull();
  }

  private void feed(PetMob mob, String food) {
    pets.player.holding(FakeItem.of(food));
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, mob, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
