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
import static org.assertj.core.api.Assertions.within;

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
  void aCarriedGrindstoneSharpensThePackWithoutDisplacingAShield() {
    pets.learn(3);
    pets.original("swords", SwordsWhetstoneRitual.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    pets.player.setLevel(1);
    pets.player.holding(FakeItem.of("bone"));
    pets.player.inventory().setItem(12, FakeItem.of("grindstone"));
    pets.player.inventory().setOffHand(FakeItem.of("shield"));
    pets.player.setSneaking(true);
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        pets.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    assertThat(pets.player.level()).isOne();
    assertThat(wolf.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(4D);
    pets.player.inventory().setOffHand(FakeItem.empty());
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        pets.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    pets.bench.advance(1);
    assertThat(wolf.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(7D);
    assertThat(pets.player.level()).isZero();
  }

  @Test
  void theSparksFlyFromTheGrindstoneAndAtMostThreeMouthsGlint() {
    pets.learn(1);
    pets.original("swords", SwordsWhetstoneRitual.class, 1);
    for (int pet = 0; pet < 5; pet++) {
      pets.wolf(1.5D + pet * 0.2D, 0.5D).setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    }
    pets.player.setLevel(10);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      whet();
      pets.bench.advance(1);

      TamingCueSpy.Sent sparks = cues.named("sharpen").getFirst();
      assertThat(sparks.at().x()).isEqualTo(2.5D);
      assertThat(sparks.at().y()).isCloseTo(62.1D, within(1.0E-9D));
      assertThat(sparks.at().z()).isEqualTo(0.5D);
      assertThat(cues.named("fang_glint")).hasSize(3);
    }
  }

  @Test
  void onlyASharpenedBiteNicksItsTargetAndAtMostOnceASecond() {
    pets.learn(1);
    pets.original("swords", SwordsWhetstoneRitual.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    pets.player.setLevel(10);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      pets.bite(wolf, zombie, 2D);
      assertThat(cues.named("fang_nick")).isEmpty();

      whet();
      pets.bench.advance(1);
      pets.bite(wolf, zombie, 2D);
      pets.bite(wolf, zombie, 2D);

      assertThat(cues.named("fang_nick")).hasSize(1);
    }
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
    pets.player.setLevel(0);

    whet();

    assertThat(wolf.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(4D);
    assertThat(pets.player.level()).isZero();
    assertThat(pets.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("1 level"));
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
