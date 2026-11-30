package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Agility, first ability: running pets dodge shots. */
class LightFootedPackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAgility.class, "agility", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aRunningPetDodgesSomeShots() {
    pets.learn(3);
    pets.upgrade("agility", Untouchable.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    int dodged = 0;
    for (int i = 0; i < 40; i++) {
      wolf.setVelocity(new Vec3(0.3D, 0D, 0D));
      dodged += shootPet(wolf).isCancelled() ? 1 : 0;
    }

    assertThat(dodged).isBetween(1, 39);
  }

  @Test
  void aStandingPetNeverDodges() {
    pets.learn(3);
    pets.upgrade("agility", Untouchable.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    int dodged = 0;
    for (int i = 0; i < 20; i++) {
      dodged += shootPet(wolf).isCancelled() ? 1 : 0;
    }

    assertThat(dodged).isZero();
  }

  private EntityDamageByEntityEvent shootPet(PetMob wolf) {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 6D, 62D, 0.5D)));
    arrow.setVelocity(new Vec3(-1D, 0D, 0D));
    return pets.bench.adapt.post(new EntityDamageByEntityEvent(wolf, arrow, arrow, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 3D, false, FinalDamage.IDENTITY));
  }
}
