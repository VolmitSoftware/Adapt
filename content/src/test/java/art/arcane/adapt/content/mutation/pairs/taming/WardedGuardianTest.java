package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Enchanting, third ability: your Protection shields the intercepting pet. */
class WardedGuardianTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillEnchanting.class, "enchanting", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anInterceptingPetHealsBackYourProtectionsShare() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", 4));
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    shot(pets.enemy("skeleton", 8.5D, 0.5D), true);

    assertThat(wolf.health()).isCloseTo(10.16D, within(1.0E-9D));
  }

  @Test
  void withoutProtectionNothingIsCut() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    shot(pets.enemy("skeleton", 8.5D, 0.5D), true);

    assertThat(wolf.health()).isEqualTo(10D);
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
