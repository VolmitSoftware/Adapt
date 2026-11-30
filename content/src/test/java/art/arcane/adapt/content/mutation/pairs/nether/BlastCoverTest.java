package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.DamageCause;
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

class BlastCoverTest {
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
  void explosionsHurtYourPetsLess() {
    nether.learn(AbilitySlot.THIRD, 1, BlastCover.class);
    FakeLiving wolf = pet(3D);

    assertThat(explode(wolf).damage()).isLessThan(10D);
  }

  @Test
  void theTopLevelGivesYourWholeWard() {
    nether.learn(AbilitySlot.THIRD, 1, BlastCover.class);
    double half = explode(pet(3D)).damage();
    nether.learn(AbilitySlot.THIRD, 3, BlastCover.class);

    assertThat(explode(pet(3D)).damage()).isLessThan(half);
  }

  @Test
  void farPetsTakeTheFullBlast() {
    nether.learn(AbilitySlot.THIRD, 1, BlastCover.class);

    assertThat(explode(pet(10D)).damage()).isEqualTo(10D);
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = nether.mob("wolf", x, 0.5D);
    wolf.setTameOwner(nether.bench.player.uuid());
    return wolf;
  }

  private EntityDamageEvent explode(FakeLiving pet) {
    return nether.bench.adapt.post(new EntityDamageEvent(pet, DamageCause.BLOCK_EXPLOSION, Id.minecraft("explosion"), 10D,
        FinalDamage.IDENTITY));
  }
}
