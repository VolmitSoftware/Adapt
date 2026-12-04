package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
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

/** A Beastmaster's Whistle gesture that does nothing says why on the action bar. */
class WhistleRefusalsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillKinetics.class, "kinetics", AbilitySlot.FIRST);
    pets.mutateOnly();
    pets.upgrade("taming", OneMind.class, 1);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void recallingWithNoPetAroundSaysSo() {
    recall();

    assertThat(pets.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("No pet to recall"));
  }

  @Test
  void recallingWhileStarvingSaysSo() {
    pets.wolf(12.5D, 0.5D);
    pets.player.setFoodLevel(0);

    recall();

    assertThat(pets.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  @Test
  void sendingWithNoPetAroundSaysSo() {
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    pets.player.holding(pets.whistle());

    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, zombie, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));

    assertThat(pets.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("No pet in range"));
  }

  @Test
  void aRecallThatWorksShowsNoRefusal() {
    pets.wolf(12.5D, 0.5D);

    recall();

    assertThat(pets.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("No pet to recall"));
  }

  private void recall() {
    pets.player.holding(pets.whistle());
    pets.player.setSneaking(true);
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        pets.player.inventory().mainHand(), null, BlockFace.UP, new Vec3(0D, 0D, 0D), UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
