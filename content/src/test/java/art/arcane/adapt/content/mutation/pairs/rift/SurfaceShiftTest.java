package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Seaborne, third ability: Surface Shift blinks a drowning player up to the nearest air. */
class SurfaceShiftTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillSeaborne.class));
    bench.player.setInWater(true);
    bench.player.setRemainingAir(0);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void drowningUnderShallowWaterBlinksYouToTheAirAbove() {
    bench.ability("rift", "seaborne", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "seaborne", AbilitySlot.THIRD, SurfaceShift.class)).isNotNull();
    water(6);

    EntityDamageEvent e = drown();

    assertThat(e.isCancelled()).isTrue();
    assertThat(bench.player.location().y()).isCloseTo(SignatureBench.Y + 6D, within(1.0E-9D));
    assertThat(bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void deepWaterNeedsAHigherLevel() {
    bench.ability("rift", "seaborne", AbilitySlot.THIRD, 1);
    water(20);
    assertThat(drown().isCancelled()).as("level 1 reaches 8 blocks").isFalse();

    bench.kit.learn("rift", "seaborne", AbilitySlot.THIRD, 3);
    assertThat(drown().isCancelled()).as("level 3 reaches 24 blocks").isTrue();
    assertThat(bench.player.location().y()).isCloseTo(SignatureBench.Y + 20D, within(1.0E-9D));
  }

  @Test
  void theShiftWaitsOutItsCooldown() {
    bench.ability("rift", "seaborne", AbilitySlot.THIRD, 3);
    water(6);
    drown();
    bench.player.moveTo(bench.player.location().add(0D, -6D, 0D));

    assertThat(drown().isCancelled()).isFalse();
  }

  @Test
  void otherDamageOrAPlayerWithAirLeftIsNotShifted() {
    bench.ability("rift", "seaborne", AbilitySlot.THIRD, 3);
    water(6);
    bench.player.setRemainingAir(100);
    assertThat(drown().isCancelled()).as("air left").isFalse();

    bench.player.setRemainingAir(0);
    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"),
        2D, FinalDamage.IDENTITY));
    assertThat(fall.isCancelled()).as("other damage").isFalse();
  }

  private void water(int depth) {
    for (int y = SignatureBench.Y; y < SignatureBench.Y + depth; y++) {
      bench.world.set(new BlockPos(0, y, 0), FakeBlockState.of("water"));
    }
  }

  private EntityDamageEvent drown() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.DROWNING, Id.minecraft("drown"), 2D,
        FinalDamage.IDENTITY));
  }

  @Test
  void theShiftCueStartsAtTheFeetAndTearsNothingSeparately() {
    bench.ability("rift", "seaborne", AbilitySlot.THIRD, 1);
    water(6);
    Loc feet = bench.player.location();

    try (RiftCueSpy cues = new RiftCueSpy()) {
      drown();

      assertThat(cues.named("surface_shift")).singleElement().satisfies((RiftCueSpy.Sent sent) -> {
        assertThat(sent.at().x()).isCloseTo(feet.x(), within(1.0E-9D));
        assertThat(sent.at().y()).isCloseTo(feet.y(), within(1.0E-9D));
        assertThat(sent.at().z()).isCloseTo(feet.z(), within(1.0E-9D));
      });
      assertThat(cues.named("surface_shift_breach")).hasSize(1);
      assertThat(cues.named("tear")).isEmpty();
    }
  }

  @Test
  void theBubbleColumnRisesBesideTheMainHand() {
    Loc feet = bench.player.location();

    Loc beside = SurfaceShift.beside(bench.player, feet);

    assertThat(beside.y()).isEqualTo(feet.y());
    assertThat(Math.hypot(beside.x() - feet.x(), beside.z() - feet.z())).isCloseTo(SurfaceShift.BESIDE, within(1.0E-9D));
  }
}
