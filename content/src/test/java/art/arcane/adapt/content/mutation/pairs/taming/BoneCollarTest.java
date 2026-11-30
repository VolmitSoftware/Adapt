package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Tragoul, second ability: a pet dying past Last Breath rises as a servant. */
class BoneCollarTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillTragOul.class, "tragoul", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetThatDiesRisesAsAServant() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    die(pets.wolf(2.5D, 0.5D));

    assertThat(skeletons()).isEqualTo(1);
  }

  @Test
  void withoutBloodBondNothingRises() {
    pets.learn(3);
    die(pets.wolf(2.5D, 0.5D));

    assertThat(skeletons()).isZero();
  }

  private int skeletons() {
    return pets.bench.world.entitiesIn(Box.around(new Vec3(2.5D, 61D, 0.5D), 4D, 4D, 4D),
        (EntityRef entity) -> Id.minecraft("skeleton").equals(entity.type())).size();
  }

  private void die(PetMob pet) {
    pets.bench.adapt.post(new EntityDeathEvent(pet, null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0));
  }
}
