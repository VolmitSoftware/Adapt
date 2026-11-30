package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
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

class GildedShadowTest {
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
  void aSneakingPlayerIsNotTargetedByPiglins() {
    nether.learn(AbilitySlot.SECOND, 1, GildedShadow.class);
    nether.bench.player.setSneaking(true);

    assertThat(target().isCancelled()).isTrue();
  }

  @Test
  void belowTheTopLevelOnlySneakingHides() {
    nether.learn(AbilitySlot.SECOND, 2, GildedShadow.class);

    assertThat(target().isCancelled()).isFalse();
  }

  @Test
  void theTopLevelHidesWithoutSneaking() {
    nether.learn(AbilitySlot.SECOND, 3, GildedShadow.class);

    assertThat(target().isCancelled()).isTrue();
  }

  @Test
  void otherMobsStillTarget() {
    nether.learn(AbilitySlot.SECOND, 3, GildedShadow.class);
    FakeLiving zombie = nether.mob("zombie", 3D, 0D);

    assertThat(nether.bench.adapt.post(new EntityTargetEvent(zombie, nether.bench.player,
        EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled()).isFalse();
  }

  private EntityTargetEvent target() {
    FakeLiving piglin = nether.mob("piglin", 3D, 0D);
    return nether.bench.adapt.post(new EntityTargetEvent(piglin, nether.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
