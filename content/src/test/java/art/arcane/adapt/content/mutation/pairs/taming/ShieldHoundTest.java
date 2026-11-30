package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Blocking, second ability: armored wolves hold their ground. */
class ShieldHoundTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBlocking.class, "blocking", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anArmoredWolfTakesLessFromTheFrontAndIsNotKnockedBack() {
    pets.learn(1);
    pets.upgrade("blocking", LivingWall.class, 1);
    PetMob wolf = armoredWolf();

    assertThat(pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 10D).damage()).isCloseTo(8D, within(1.0E-9D));
    assertThat(pets.bench.adapt.post(new EntityKnockbackEvent(wolf, EntityKnockbackEvent.Cause.ENTITY_ATTACK, new Vec3(1D, 0D, 0D))).isCancelled()).isTrue();
  }

  @Test
  void aHitFromBehindIsWhole() {
    pets.learn(3);
    pets.upgrade("blocking", LivingWall.class, 1);
    PetMob wolf = armoredWolf();

    assertThat(pets.bite(pets.enemy("zombie", -1.5D, 0.5D), wolf, 10D).damage()).isEqualTo(10D);
  }

  private PetMob armoredWolf() {
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.moveTo(new Loc(pets.bench.world, 1.5D, 61D, 0.5D, -90F, 0F));
    wolf.setEquipment(EquipmentSlot.BODY, FakeItem.of("wolf_armor"));
    return wolf;
  }
}
