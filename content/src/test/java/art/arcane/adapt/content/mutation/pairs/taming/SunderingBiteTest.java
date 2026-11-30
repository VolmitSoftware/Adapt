package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeShieldSplitter;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Axes, first ability: pet bites strip armor and knock shields out. */
class SunderingBiteTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAxes.class, "axes", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aBiteStripsArmorWithSunder() {
    pets.learn(1);
    pets.upgrade("axes", SunderingCleave.class, 1);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isLessThan(10D);
  }

  @Test
  void aBiteOnARaisedShieldKnocksItOut() {
    pets.learn(3);
    pets.original("axes", AxeShieldSplitter.class, 1);
    FakePlayer rival = pets.bench.platform.player("Rival", 3.5D, 61D, 0.5D);
    rival.setHandRaised(true);
    rival.setActiveItem(FakeItem.of("shield"));

    pets.bite(pets.wolf(1.5D, 0.5D), rival, 2D);

    assertThat(rival.cooldownTicks(Id.minecraft("shield"))).isEqualTo(100);
  }

  @Test
  void withoutSunderTheArmorStays() {
    pets.learn(3);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }
}
