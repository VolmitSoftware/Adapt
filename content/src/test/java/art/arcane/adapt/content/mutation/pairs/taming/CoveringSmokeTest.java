package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillStealth;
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

/** Taming leading Stealth, third ability: the intercepting pet bursts into smoke. */
class CoveringSmokeTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillStealth.class, "stealth", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anInterceptHidesYou() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("stealth", PhantomDecoy.class, 1);
    pets.wolf(1.5D, 0.5D);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);
    skeleton.setTarget(pets.player);

    shot(skeleton, true);

    assertThat(pets.player.effect(Id.minecraft("invisibility")).durationTicks()).isEqualTo(40);
    assertThat(skeleton.target()).isNull();
  }

  @Test
  void withoutBloodBondNothingHides() {
    pets.learn(3);
    pets.wolf(1.5D, 0.5D);

    shot(pets.enemy("skeleton", 8.5D, 0.5D), true);

    assertThat(pets.player.hasEffect(Id.minecraft("invisibility"))).isFalse();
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
