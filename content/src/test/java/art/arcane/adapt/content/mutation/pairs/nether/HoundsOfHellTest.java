package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HoundsOfHellTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void petsNearYouInTheNetherTakeNoFire() {
    nether.learn(AbilitySlot.FIRST, 1, HoundsOfHell.class);
    FakeLiving wolf = pet(3D);

    assertThat(burn(wolf).isCancelled()).isTrue();
  }

  @Test
  void petsOutOfRangeStillBurn() {
    nether.learn(AbilitySlot.FIRST, 1, HoundsOfHell.class);
    FakeLiving wolf = pet(8D);

    assertThat(burn(wolf).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelBiteAlwaysIgnites() {
    nether.learn(AbilitySlot.FIRST, 3, HoundsOfHell.class);
    FakeLiving wolf = pet(2D);
    FakeLiving zombie = nether.zombie(3D, 0.5D);

    nether.bench.adapt.post(new EntityDamageByEntityEvent(zombie, wolf, wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    nether.bench.advance(1);

    assertThat(zombie.fireTicks()).isPositive();
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = nether.mob("wolf", x, 0.5D);
    wolf.setTameOwner(nether.bench.player.uuid());
    return wolf;
  }

  private EntityDamageEvent burn(FakeLiving pet) {
    return nether.bench.adapt.post(new EntityDamageEvent(pet, DamageCause.LAVA, Id.minecraft("lava"), 4D, FinalDamage.IDENTITY));
  }
}
