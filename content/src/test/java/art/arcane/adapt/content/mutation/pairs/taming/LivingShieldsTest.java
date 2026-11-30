package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Blocking, first ability: intercepted shots go back and mend your shield. */
class LivingShieldsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBlocking.class, "blocking", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anInterceptSendsTheShotBackAndMendsYourShield() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("blocking", MirrorGuard.class, 1);
    pets.wolf(1.5D, 0.5D);
    FakeItem shield = FakeItem.tool("shield", 300).withDamage(10);
    pets.player.inventory().setOffHand(shield);

    EntityDamageByEntityEvent e = shot(pets.enemy("skeleton", 8.5D, 0.5D), true);

    assertThat(((FakeProjectile) e.damager()).shooter()).isSameAs(pets.player);
    assertThat(pets.player.inventory().offHand().damage()).isEqualTo(6);
  }

  @Test
  void withoutMirrorBlockNothingReturns() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.wolf(1.5D, 0.5D);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);

    EntityDamageByEntityEvent e = shot(skeleton, true);

    assertThat(((FakeProjectile) e.damager()).shooter()).isSameAs(skeleton);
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
