package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Taming, third ability: Pet Riposte arms the riposte when a pet near you is hit. */
class PetRiposteTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillTaming.class, "taming", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aPetStruckNearYouArmsTheRiposte() {
    swords.ability(1);
    swords.riposteWindow();
    assertThat(swords.handler(PetRiposte.class)).isNotNull();

    bite(pet(3D));

    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isTrue();
    assertThat(swords.bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelReachesFartherPets() {
    swords.ability(1);
    swords.riposteWindow();
    FakeLiving far = pet(9D);
    bite(far);
    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isFalse();

    swords.ability(3);
    bite(far);

    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItArmsNothing() {
    swords.ability(0);

    bite(pet(3D));

    assertThat(SwordsKit.riposteArmed(swords.bench.player)).isFalse();
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = swords.bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(swords.bench.world, x, 61D, 0.5D)));
    wolf.setTameOwner(swords.bench.player.uuid());
    return wolf;
  }

  private void bite(FakeLiving pet) {
    swords.bench.adapt.post(new EntityDamageByEntityEvent(pet, swords.zombie, swords.zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }
}
