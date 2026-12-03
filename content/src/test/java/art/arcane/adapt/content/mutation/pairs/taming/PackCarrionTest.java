package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Tragoul, first ability: pet kills set off Corpse Explosion and heal the pet. */
class PackCarrionTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillTragOul.class, "tragoul", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetsKillBlastsNearbyEnemiesAndHealsThePet() {
    pets.learn(1);
    pets.upgrade("tragoul", PlagueNova.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);
    PetMob corpse = pets.enemy("zombie", 3.5D, 0.5D);
    PetMob near = pets.enemy("zombie", 4.5D, 0.5D);

    pets.kill(corpse, wolf);

    assertThat(near.health()).isLessThan(20D);
    assertThat(wolf.health()).isGreaterThan(10D);
  }

  @Test
  void aPetKillCreditedToYouStillBlasts() {
    pets.learn(1);
    pets.upgrade("tragoul", PlagueNova.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob near = pets.enemy("zombie", 4.5D, 0.5D);

    pets.ownerCreditedKill(pets.enemy("zombie", 3.5D, 0.5D), wolf);

    assertThat(near.health()).isLessThan(20D);
  }

  @Test
  void yourOwnKillSetsOffCorpseExplosion() {
    pets.mutateOnly();
    pets.upgrade("tragoul", PlagueNova.class, 1);
    PetMob near = pets.enemy("zombie", 4.5D, 0.5D);

    pets.ownKill(pets.enemy("zombie", 3.5D, 0.5D));
    pets.bench.platform.scheduler().advance(5);

    assertThat(near.health()).isLessThan(20D);
  }

  @Test
  void aPetKillCreditedToYouDoesNotSetOffCorpseExplosionAgain() {
    pets.mutateOnly();
    pets.upgrade("tragoul", PlagueNova.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob near = pets.enemy("zombie", 4.5D, 0.5D);

    pets.ownerCreditedKill(pets.enemy("zombie", 3.5D, 0.5D), wolf);
    pets.bench.platform.scheduler().advance(5);

    assertThat(near.health()).isEqualTo(20D);
  }

  @Test
  void withoutCorpseExplosionNothingBlasts() {
    pets.learn(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob near = pets.enemy("zombie", 4.5D, 0.5D);

    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), wolf);

    assertThat(near.health()).isEqualTo(20D);
  }
}
