package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Nether, first ability: crimson fungus bonds hoglins. */
class HoglinTamerTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillNether.class, "nether", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void feedingHoglinsCanBondOneToYou() {
    pets.learn(3);
    PetMob hoglin = pets.animal("hoglin", 2.5D, 0.5D);
    for (int i = 0; i < 30 && BondedBeasts.owner(hoglin) == null; i++) {
      feed(hoglin);
    }

    assertThat(BondedBeasts.owner(hoglin)).isEqualTo(pets.player.uuid());
  }

  @Test
  void aCowIsNotBonded() {
    pets.learn(3);
    PetMob cow = pets.animal("cow", 2.5D, 0.5D);
    for (int i = 0; i < 10; i++) {
      feed(cow);
    }

    assertThat(BondedBeasts.owner(cow)).isNull();
  }

  @Test
  void aBondedHoglinStopsAttackingYou() {
    pets.learn(3);
    PetMob hoglin = pets.animal("hoglin", 2.5D, 0.5D);
    pets.bench.platform.host().animals().brainTarget(hoglin, pets.player);
    for (int i = 0; i < 30 && BondedBeasts.owner(hoglin) == null; i++) {
      feed(hoglin);
    }
    pets.bench.advance(1);
    pets.bench.platform.host().animals().tickTargeting(hoglin);

    assertThat(BondedBeasts.owner(hoglin)).isEqualTo(pets.player.uuid());
    assertThat(hoglin.target()).isNull();
  }

  @Test
  void anUnbondedHoglinKeepsAttacking() {
    PetMob hoglin = pets.animal("hoglin", 2.5D, 0.5D);
    pets.bench.platform.host().animals().brainTarget(hoglin, pets.player);
    for (int i = 0; i < 10; i++) {
      feed(hoglin);
    }
    pets.bench.advance(1);
    pets.bench.platform.host().animals().tickTargeting(hoglin);

    assertThat(BondedBeasts.owner(hoglin)).isNull();
    assertThat(hoglin.target()).isSameAs(pets.player);
  }

  private void feed(PetMob mob) {
    pets.player.holding(FakeItem.of("crimson_fungus"));
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, mob, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
