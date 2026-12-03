package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.WitherKing;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Nether, third ability: pet kills of wither skeletons pay Wither Harvest. */
class PackHarvestTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillNether.class, "nether", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetsWitherSkeletonKillDropsBonesAndCoal() {
    pets.learn(3);
    pets.upgrade("nether", WitherKing.class, 1);

    EntityDeathEvent death = pets.kill(pets.enemy("wither_skeleton", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(death.drops()).extracting(ItemRef::type).contains(Id.minecraft("bone"), Id.minecraft("coal"));
  }

  @Test
  void aPetKillCreditedToYouPaysOnlyThePackShareNotWitherHarvestAgain() {
    pets.learn(3);
    WitherKing king = pets.upgrade("nether", WitherKing.class, 1);

    EntityDeathEvent death = pets.ownerCreditedKill(pets.enemy("wither_skeleton", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(bones(death)).isEqualTo(king.getBonusBones(1));
  }

  @Test
  void yourOwnKillStillPaysWitherHarvest() {
    pets.learn(3);
    WitherKing king = pets.upgrade("nether", WitherKing.class, 1);

    EntityDeathEvent death = pets.ownKill(pets.enemy("wither_skeleton", 3.5D, 0.5D));

    assertThat(bones(death)).isEqualTo(king.getBonusBones(1));
  }

  private static int bones(EntityDeathEvent death) {
    return death.drops().stream().filter((ItemRef drop) -> Id.minecraft("bone").equals(drop.type())).mapToInt(ItemRef::amount).sum();
  }

  @Test
  void withoutWitherHarvestNothingIsAdded() {
    pets.learn(3);

    EntityDeathEvent death = pets.kill(pets.enemy("wither_skeleton", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(death.drops()).isEmpty();
  }

  @Test
  void otherKillsAreNotHarvested() {
    pets.learn(3);
    pets.upgrade("nether", WitherKing.class, 1);

    assertThat(pets.kill(pets.enemy("skeleton", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D)).drops()).isEmpty();
  }
}
