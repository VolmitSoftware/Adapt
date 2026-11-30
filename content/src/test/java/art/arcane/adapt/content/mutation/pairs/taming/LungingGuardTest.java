package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsLungeConductor;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillKinetics;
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

/** Taming leading Kinetics, third ability: pets intercept from farther away. */
class LungingGuardTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillKinetics.class, "kinetics", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetJustPastGuardianInstinctsReachCanStillTakeTheShot() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 3);
    pets.original("kinetics", KineticsLungeConductor.class, 1);
    pets.wolf(14.5D, 0.5D);
    int taken = 0;
    for (int i = 0; i < 40 && taken == 0; i++) {
      pets.bench.advance(25);
      taken += shot(pets.enemy("skeleton", 8.5D, 0.5D), false).isCancelled() ? 1 : 0;
    }

    assertThat(taken).isPositive();
  }

  @Test
  void withoutTheAbilityAFarPetStaysPut() {
    pets.mutateOnly();
    pets.upgrade("taming", BloodBond.class, 3);
    pets.wolf(14.5D, 0.5D);

    assertThat(shot(pets.enemy("skeleton", 8.5D, 0.5D), false).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent shot(PetMob shooter, boolean taken) {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 6D, 62D, 0.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(-1D, 0D, 0D));
    EntityDamageByEntityEvent e = new EntityDamageByEntityEvent(pets.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY);
    e.setCancelled(taken);
    return pets.bench.adapt.post(e);
  }
}
