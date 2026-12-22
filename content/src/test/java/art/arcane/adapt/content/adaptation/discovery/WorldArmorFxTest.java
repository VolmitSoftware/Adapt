package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class WorldArmorFxTest {
  private static WorldArmorFx.Shown fired(WorldArmorFx.Shown last, double after, long now, WorldArmorFx.Fire fire) {
    return last == null ? WorldArmorFx.Shown.first(after, now, fire) : last.next(after, now, fire);
  }

  @Test
  void walkingIntoATunnelFiresOnceAndTheSmallStepsAfterAreSilent() {
    WorldArmorFx.Shown shown = null;
    int fires = 0;
    long now = 0L;
    for (double after : new double[]{3D, 5.1D, 5.6D, 5.9D}) {
      WorldArmorFx.Fire fire = WorldArmorFx.gate(shown, after, now);
      if (fire != WorldArmorFx.Fire.NONE) {
        fires++;
        shown = fired(shown, after, now, fire);
      }
      now += 3_000L;
    }

    assertThat(fires).isEqualTo(1);
  }

  @Test
  void leavingFiresOnceTheArmorDropsUnderAHalf() {
    WorldArmorFx.Shown shown = WorldArmorFx.Shown.first(2D, 0L, WorldArmorFx.Fire.ARRIVE);

    assertThat(WorldArmorFx.gate(shown, 0.7D, 5_000L)).isEqualTo(WorldArmorFx.Fire.NONE);
    assertThat(WorldArmorFx.gate(shown, 0.4D, 5_000L)).isEqualTo(WorldArmorFx.Fire.LEAVE);
    assertThat(WorldArmorFx.Fire.LEAVE.falling()).isTrue();
  }

  @Test
  void noTwoFiresComeWithinThreeSeconds() {
    WorldArmorFx.Shown shown = WorldArmorFx.Shown.first(3D, 0L, WorldArmorFx.Fire.ARRIVE);

    assertThat(WorldArmorFx.gate(shown, 0.2D, 2_000L)).isEqualTo(WorldArmorFx.Fire.NONE);
    assertThat(WorldArmorFx.gate(shown, 0.2D, 3_000L)).isEqualTo(WorldArmorFx.Fire.LEAVE);
  }

  @Test
  void aLargeShiftFiresAtMostOnceInTwelveSeconds() {
    WorldArmorFx.Shown shown = WorldArmorFx.Shown.first(2D, 0L, WorldArmorFx.Fire.ARRIVE);
    WorldArmorFx.Fire rise = WorldArmorFx.gate(shown, 6D, 4_000L);
    assertThat(rise).isEqualTo(WorldArmorFx.Fire.RISE);
    shown = shown.next(6D, 4_000L, rise);

    assertThat(WorldArmorFx.gate(shown, 2.5D, 8_000L)).isEqualTo(WorldArmorFx.Fire.NONE);
    assertThat(WorldArmorFx.gate(shown, 2.5D, 16_000L)).isEqualTo(WorldArmorFx.Fire.DROP);
  }

  @Test
  void theChipsComeFromAWallAtHipHeightElseTheFloor() {
    FakeWorld world = new FakeWorld("armor");
    Loc feet = new Loc(world, 0.5D, 64D, 0.5D);

    assertThat(WorldArmorFx.sourceFace(feet)).isEqualTo(WorldArmorFx.FLOOR_FACE);

    world.set(2, 64, 0, "stone_bricks");
    Vec3 face = WorldArmorFx.sourceFace(feet);

    assertThat(face.x()).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(face.y()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(face.z()).isCloseTo(0D, within(1.0E-9D));
  }

  @Test
  void theShellsBlockIsItsMostCommonOne() {
    assertThat(WorldArmor.dominant(Map.of(Id.minecraft("stone"), 40, Id.minecraft("oak_log"), 3))).isEqualTo(Id.minecraft("stone"));
    assertThat(WorldArmor.dominant(Map.of())).isNull();
  }

  @Test
  void theSeatsAreTheShinsAndShoulders() {
    FakeWorld world = new FakeWorld("armor");
    assertThat(WorldArmorFx.seats(new Loc(world, 0D, 64D, 0D)))
        .extracting(Vec3::y).containsExactly(0.35D, 0.35D, 1.35D, 1.35D);
  }
}
