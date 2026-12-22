package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Excavation, third ability: Earthbound Pearl softens pearl landings on soft ground. */
class EarthboundPearlTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onlyASoftLandingGivesTheDiggingBurst() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 3);
    assertThat(landOn("stone", "ender_pearl").damage()).isEqualTo(2D);
    assertThat(bench.player.effect(Id.minecraft("haste"))).isNull();
    landOn("sand", "ender_pearl");
    assertThat(bench.player.effect(Id.minecraft("haste")).amplifier()).isEqualTo(1);
  }

  @Test
  void aPearlLandingOnSoftGroundHurtsHalfAtTheFirstLevel() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "excavation", AbilitySlot.THIRD, EarthboundPearl.class)).isNotNull();
    double hard = landOn("stone", "ender_pearl").damage();

    EntityDamageEvent soft = landOn("dirt", "ender_pearl");

    assertThat(soft.isCancelled()).isFalse();
    assertThat(hard).isCloseTo(3D, within(1.0E-9D));
    assertThat(soft.damage()).isCloseTo(2D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelTakesTheWholeLanding() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 3);

    assertThat(landOn("sand", "ender_pearl").isCancelled()).isTrue();
  }

  @Test
  void otherDamageOnSoftGroundStaysWhole() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 3);
    double hard = landOn("stone", "magic").damage();

    assertThat(landOn("gravel", "magic").damage()).isEqualTo(hard);
  }

  @Test
  void aPlayerWhoHasNotLearnedItTakesTheFullLanding() {
    bench.kit.mutate("rift", "excavation");
    double hard = landOn("stone", "ender_pearl").damage();

    assertThat(landOn("dirt", "ender_pearl").damage()).isEqualTo(hard);
  }

  private EntityDamageEvent landOn(String ground, String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(ground));
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft(type), 4D,
        FinalDamage.IDENTITY));
  }

  @Test
  void theLandingThrowsUpTheGroundItHitAndPlaysItsFall() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 1);
    for (String ground : List.of("sand", "gravel", "soul_sand")) {
      try (RiftCueSpy cues = new RiftCueSpy()) {
        landOn(ground, "ender_pearl");

        assertThat(cues.named("earthbound_pearl")).singleElement().satisfies((RiftCueSpy.Sent sent) -> {
          assertThat(sent.args().id("block", null)).isEqualTo(Id.minecraft(ground));
          assertThat(sent.args().id("fall", null)).isEqualTo(Id.minecraft("block.stone.fall"));
        });
      }
    }
  }

  @Test
  void aSnowLayerOverStoneLandsInTheSnow() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 1);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of("snow"));

    try (RiftCueSpy cues = new RiftCueSpy()) {
      landOn("stone", "ender_pearl");

      assertThat(cues.named("earthbound_pearl")).singleElement()
          .satisfies((RiftCueSpy.Sent sent) -> assertThat(sent.args().id("block", null)).isEqualTo(Id.minecraft("snow")));
    }
  }

  @Test
  void theFallbackIsTheGroundCrumblingWithNoCloud() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 1);
    bench.platform.fx().clear();

    landOn("sand", "ender_pearl");

    assertThat(bench.platform.fx().particles())
        .noneMatch((RecordingFx.Particle particle) -> particle.spec().type().equals(Id.minecraft("cloud")));
  }

  @Test
  void aBreakSoundNamesItsSiblingEvents() {
    assertThat(RiftPairs.blockSound(Id.minecraft("block.sand.break"), "fall")).isEqualTo(Id.minecraft("block.sand.fall"));
    assertThat(RiftPairs.blockSound(Id.minecraft("block.deepslate.break"), "hit"))
        .isEqualTo(Id.minecraft("block.deepslate.hit"));
  }
}
