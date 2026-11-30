package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GhastShelterTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aPlayerBehindYourShieldTakesLessBlast() {
    nether.learn(AbilitySlot.SECOND, 1, GhastShelter.class);
    nether.bench.player.setBlocking(true);

    assertThat(explode(ally(-2D)).damage()).isLessThan(10D);
  }

  @Test
  void aPlayerInFrontIsNotCovered() {
    nether.learn(AbilitySlot.SECOND, 3, GhastShelter.class);
    nether.bench.player.setBlocking(true);

    assertThat(explode(ally(3D)).damage()).isEqualTo(10D);
  }

  @Test
  void withoutBlockingNobodyIsCovered() {
    nether.learn(AbilitySlot.SECOND, 3, GhastShelter.class);

    assertThat(explode(ally(-2D)).damage()).isEqualTo(10D);
  }

  private FakePlayer ally(double z) {
    return nether.bench.platform.player("Ally", 0.5D, SignatureBench.Y, 0.5D + z);
  }

  private EntityDamageEvent explode(FakePlayer victim) {
    return nether.bench.adapt.post(new EntityDamageEvent(victim, DamageCause.BLOCK_EXPLOSION, Id.minecraft("explosion"), 10D,
        FinalDamage.IDENTITY));
  }
}
