package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AshCoverTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void crouchingStopsTheFirstFireballBeforeItIsFired() {
    nether.learn(AbilitySlot.THIRD, 3, AshCover.class);
    nether.bench.player.setSneaking(true);
    assertThat(target("zombie").isCancelled()).isFalse();
    assertThat(target("ghast").isCancelled()).isTrue();
    nether.bench.player.setSneaking(false);
    assertThat(target("blaze").isCancelled()).isTrue();
  }

  @Test
  void survivingAFireballHidesYouFromGhasts() {
    nether.learn(AbilitySlot.THIRD, 1, AshCover.class);
    nether.blast(nether.fireball(new Loc(nether.bench.world, 1D, 62D, 1D)), nether.bench.player, 2D);

    assertThat(target("ghast").isCancelled()).isTrue();
    assertThat(target("blaze").isCancelled()).isTrue();
  }

  @Test
  void otherMobsStillSeeYou() {
    nether.learn(AbilitySlot.THIRD, 3, AshCover.class);
    nether.blast(nether.fireball(new Loc(nether.bench.world, 1D, 62D, 1D)), nether.bench.player, 2D);

    assertThat(target("zombie").isCancelled()).isFalse();
  }

  @Test
  void withoutAFireballGhastsSeeYou() {
    nether.learn(AbilitySlot.THIRD, 3, AshCover.class);

    assertThat(target("ghast").isCancelled()).isFalse();
  }

  private EntityTargetEvent target(String type) {
    FakeLiving mob = nether.mob(type, 10D, 0.5D);
    return nether.bench.adapt.post(new EntityTargetEvent(mob, nether.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
