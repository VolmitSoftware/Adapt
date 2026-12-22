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

class LavaLeashTest {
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
  void petsBehindYouCrossLavaUnburnt() {
    nether.learn(AbilitySlot.SECOND, 1, LavaLeash.class);
    nether.lavaUnderfoot();
    FakeLiving wolf = pet(2D);

    nether.step(nether.bench.player);

    assertThat(burn(wolf).isCancelled()).isTrue();
  }

  @Test
  void theFirstLevelCarriesTwoPets() {
    nether.learn(AbilitySlot.SECOND, 1, LavaLeash.class);
    nether.lavaUnderfoot();
    FakeLiving first = pet(2D);
    FakeLiving second = pet(-2D);

    FakeLiving third = pet(4D);
    nether.step(nether.bench.player);

    assertThat(burn(first).isCancelled()).isTrue();
    assertThat(burn(second).isCancelled()).isTrue();
    assertThat(burn(third).isCancelled()).isFalse();
  }

  @Test
  void offLavaPetsAreNotCarried() {
    nether.learn(AbilitySlot.SECOND, 3, LavaLeash.class);
    FakeLiving wolf = pet(2D);

    nether.step(nether.bench.player);

    assertThat(burn(wolf).isCancelled()).isFalse();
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
