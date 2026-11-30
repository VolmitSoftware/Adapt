package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.testkit.FakeItem;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Discovery, first ability: young take after the better parent. */
class PedigreeBreedingTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillDiscovery.class, "discovery", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void theFoalClosesHalfTheGapToTheFasterParent() {
    pets.learn(1);
    pets.upgrade("discovery", Omniscience.class, 1);

    PetMob foal = breed();

    assertThat(foal.attributeBase(Attributes.MOVEMENT_SPEED)).isCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityTheFoalKeepsItsRoll() {
    pets.mutateOnly();
    pets.upgrade("discovery", Omniscience.class, 1);

    assertThat(breed().attributeBase(Attributes.MOVEMENT_SPEED)).isEqualTo(0.2D);
  }

  private PetMob breed() {
    PetMob mother = pets.animal("horse", 5.5D, 0.5D);
    PetMob father = pets.animal("horse", 5.5D, 1.5D);
    PetMob foal = pets.animal("horse", 5.5D, 0.5D);
    mother.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.3D);
    father.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.22D);
    foal.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.2D);
    pets.bench.adapt.post(new EntityBreedEvent(foal, mother, father, pets.player, FakeItem.of("golden_carrot"), 1));
    return foal;
  }
}
