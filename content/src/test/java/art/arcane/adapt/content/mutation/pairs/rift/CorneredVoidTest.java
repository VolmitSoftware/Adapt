package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.RecordingFx;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Hunter, third ability: Cornered Void sets off the Hunter hit reactions on a save. */
class CorneredVoidTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id SPEED = Id.minecraft("speed");

  @Test
  void blinkingNearAHunterTargetTriggersTheReactionsWithoutTakingAHit() {
    bench.ability("rift", "hunter", AbilitySlot.THIRD, 3);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    RiftArrivalMoves.zombie(bench, 3D).trait(EntityTrait.MONSTER);
    RiftArrivalMoves.blink(bench, bench.player.location().add(5D, 0D, 0D));
    assertThat(bench.player.effect(REGENERATION)).isNotNull();
    assertThat(bench.player.effect(SPEED)).isNotNull();
  }

  @Test
  void aSaveSetsOffEveryReactionAtHalfStrength() {
    bench.ability("rift", "hunter", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "hunter", AbilitySlot.THIRD, CorneredVoid.class)).isNotNull();
    bench.upgrade("hunter", BloodFrenzy.class, 1);

    VoidSaveBench.save(bench);

    assertThat(bench.player.effect(REGENERATION)).isNotNull();
    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(30);
    assertThat(bench.player.effect(SPEED)).isNotNull();
  }

  @Test
  void theTopLevelRunsAtFullStrength() {
    bench.ability("rift", "hunter", AbilitySlot.THIRD, 3);
    bench.upgrade("hunter", BloodFrenzy.class, 1);

    VoidSaveBench.save(bench);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(60);
  }

  @Test
  void onlyTheReactionsYouHoldGoOff() {
    bench.ability("rift", "hunter", AbilitySlot.THIRD, 3);

    VoidSaveBench.save(bench);

    assertThat(bench.player.effect(REGENERATION)).isNull();
    assertThat(bench.player.effect(SPEED)).isNull();
  }

  @Test
  void aPlainBlinkSetsOffNothing() {
    bench.ability("rift", "hunter", AbilitySlot.THIRD, 3);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    VoidSaveBench.ready(bench);

    VoidSaveBench.blink(bench, bench.player.location(), bench.player.location().add(5D, 0D, 0D));

    assertThat(bench.player.effect(SPEED)).isNull();
  }

  @Test
  void aSaveSendsOneCueAndNoAngryFaces() {
    bench.ability("rift", "hunter", AbilitySlot.THIRD, 3);
    bench.upgrade("hunter", BloodFrenzy.class, 1);
    VoidSaveBench.ready(bench);
    bench.platform.fx().clear();

    try (RiftCueSpy cues = new RiftCueSpy()) {
      VoidSaveBench.save(bench);

      assertThat(cues.named("cornered_void")).hasSize(1);
    }
    assertThat(bench.platform.fx().particles())
        .noneMatch((RecordingFx.Particle particle) -> particle.spec().type().equals(Id.minecraft("angry_villager")));
  }
}
