package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.item.BoundEyeOfEnder;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Rift, third ability: saved pets go to your bound Rift Gate eye. */
class GateHomeTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRift.class, "rift", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aSavedPetIsSentToYourBoundEye() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.player.inventory().addItem(BoundEyeOfEnder.withData(new Loc(pets.bench.world, 40D, 60D, 40D)));

    PetMob wolf = savedWolf();
    pets.bench.advance(5);

    assertThat(wolf.location().x()).isEqualTo(40.5D);
    assertThat(wolf.location().z()).isEqualTo(40.5D);
  }

  @Test
  void withoutABoundEyeThePetStaysBesideYou() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);

    PetMob wolf = savedWolf();
    pets.bench.advance(5);

    assertThat(wolf.location().distance(pets.player.location())).isLessThan(3D);
  }

  @Test
  void theArrivalAtTheEyeIsSeenAndHeard() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.player.inventory().addItem(BoundEyeOfEnder.withData(new Loc(pets.bench.world, 12D, 60D, 12D)));

    savedWolf();
    pets.bench.advance(5);

    assertThat(pets.portalsAt(12.5D, 12.5D)).isPositive();
    assertThat(pets.player.heardSounds()).contains(Sounds.ENTITY_ENDERMAN_TELEPORT);
  }

  private PetMob savedWolf() {
    PetMob wolf = pets.wolf(5.5D, 0.5D);
    wolf.setHealth(2D);
    pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
    return wolf;
  }
}
