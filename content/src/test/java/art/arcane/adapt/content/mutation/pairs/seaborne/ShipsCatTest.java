package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Taming, third ability: Ship's Cat brings its own catch while you fish. */
class ShipsCatTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void yourCatNearbyBringsAFish() {
    sea.ability(AbilitySlot.THIRD, 1, ShipsCat.class);
    FakeLiving cat = cat();
    cat.setTameOwner(sea.bench.player.uuid());
    int before = sea.bench.world.items().size();

    sea.catchFish("bowl", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 2);
  }

  @Test
  void aStrayCatBringsNothing() {
    sea.ability(AbilitySlot.THIRD, 3, ShipsCat.class);
    cat();
    int before = sea.bench.world.items().size();

    sea.catchFish("bowl", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  @Test
  void aWoundCallsOffTheAttackerAndThePackCountersDuringTheInk() {
    sea.ability(AbilitySlot.THIRD, 3, ShipsCat.class);
    SeaMob wolf = wolf(2D);
    SeaMob ally = wolf(2.3D);
    SeaMob zombie = sea.monster(3D);
    zombie.setTarget(wolf);

    assertThat(hit(wolf, zombie, 99D).isCancelled()).isTrue();
    assertThat(wolf.hasEffect(Id.minecraft("speed"))).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isTrue();
    assertThat(zombie.target()).isNull();
    assertThat(wolf.pathedTo()).isEqualTo(sea.bench.player.location());
    assertThat(sea.bench.adapt.post(new EntityTargetEvent(zombie, wolf, EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled()).isTrue();
    assertThat(hit(zombie, ally, 5D).damage()).isEqualTo(7D);
    assertThat(hit(wolf, zombie, 99D).isCancelled()).isFalse();
    assertThat(hit(ally, zombie, 99D).isCancelled()).isTrue();
  }

  @Test
  void smallHitsAndDistantOrUnownedPetsDoNotTriggerInk() {
    sea.ability(AbilitySlot.THIRD, 2, ShipsCat.class);
    SeaMob wolf = wolf(2D);
    SeaMob zombie = sea.monster(3D);
    assertThat(hit(wolf, zombie, 1D).isCancelled()).isFalse();
    assertThat(hit(wolf(40D), zombie, 99D).isCancelled()).isFalse();
    assertThat(hit(sea.monster(2D), zombie, 99D).isCancelled()).isFalse();
    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isFalse();
  }

  @Test
  void fishingDoesNotSpendARescue() {
    sea.ability(AbilitySlot.THIRD, 1, ShipsCat.class);
    cat().setTameOwner(sea.bench.player.uuid());
    sea.catchFish("bowl", 3D, SignatureBench.Y, 0.5D);
    assertThat(hit(wolf(2D), sea.monster(3D), 99D).isCancelled()).isTrue();
  }

  private SeaMob wolf(double x) {
    SeaMob pet = sea.bench.world.add(new SeaMob(Id.minecraft("wolf"), new Loc(sea.bench.world, x, SignatureBench.Y, 0.5D)));
    pet.setTameOwner(sea.bench.player.uuid());
    return pet;
  }

  private EntityDamageByEntityEvent hit(SeaMob target, SeaMob source, double damage) {
    return sea.bench.adapt.post(new EntityDamageByEntityEvent(target, source, source, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private FakeLiving cat() {
    return sea.bench.world.add(new FakeLiving(Id.minecraft("cat"), new Loc(sea.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
  }
}
