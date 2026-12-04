package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Swords, third ability: a grindstone sharpens your pets. */
class WhettedFangsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillSwords.class, "swords", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void sneakClickingAGrindstoneSharpensYourPetsForLevels() {
    pets.learn(1);
    pets.original("swords", SwordsWhetstoneRitual.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    pets.player.setLevel(10);

    whet();

    assertThat(wolf.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(5D);
    assertThat(pets.player.level()).isEqualTo(7);
  }

  @Test
  void withTooFewLevelsNothingHappens() {
    pets.learn(3);
    pets.original("swords", SwordsWhetstoneRitual.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    pets.player.setLevel(4);

    whet();

    assertThat(wolf.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(4D);
    assertThat(pets.player.level()).isEqualTo(4);
    assertThat(pets.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("5 levels"));
  }

  @Test
  void withNoPetNearbyItSaysSo() {
    pets.learn(1);
    pets.original("swords", SwordsWhetstoneRitual.class, 1);
    pets.player.setLevel(10);

    whet();

    assertThat(pets.player.level()).isEqualTo(10);
    assertThat(pets.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("No pet nearby"));
  }

  private void whet() {
    pets.bench.world.set(new BlockPos(2, 61, 0), FakeBlockState.of("grindstone"));
    pets.player.holding(FakeItem.of("bone"));
    pets.player.setSneaking(true);
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        pets.player.inventory().mainHand(), pets.bench.world.blockAt(2, 61, 0), BlockFace.UP, new Vec3(2.5D, 62D, 0.5D),
        UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
