package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.fx.ProgressMagic.Flight;
import art.arcane.adapt.api.fx.ProgressMagic.Spark;
import art.arcane.adapt.api.fx.ProgressMagic.Wake;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProgressWakeTest {
  @Test
  void stormlordStrokeCarriesTheStormWakeWhileTheOtherTidesKeepSpray() {
    Id seaborne = Id.adapt("seaborne");
    assertThat(ProgressMagic.mastery(seaborne, Id.adapt("seaborne/stormlord")).getFirst().wake()).isEqualTo(Wake.STORM);
    assertThat(ProgressMagic.mastery(seaborne, Id.adapt("seaborne/deepdiver")).getFirst().wake()).isEqualTo(Wake.SPRAY);
    assertThat(ProgressMagic.mastery(seaborne, Id.adapt("seaborne/tideguard")).getFirst().wake()).isEqualTo(Wake.SPRAY);
  }

  @Test
  void stormMotesFallInAZigZagFromTheirWaypoints() {
    Flight storm = new Flight(0, 20, 0.14, false, List.of(new Vec3(-1, 1, 0), new Vec3(0, 2, 0), new Vec3(1, 1, 0)), Wake.STORM);
    Flight spray = new Flight(0, 20, 0.14, false, storm.path(), Wake.SPRAY);
    for (int index : new int[]{3, 4}) {
      double birth = index == 3 ? 0.69 * 20 : 0.94 * 20;
      Vec3 origin = storm.point(birth);
      double previous = origin.y();
      double sign = 0;
      int bends = 0;
      for (int step = 1; step < 6; step++) {
        Spark spark = storm.spark(index, birth + step);
        assertThat(spark.size()).as("mote %d step %d", index, step).isPositive();
        assertThat(spark.at().y()).as("mote %d falls at step %d", index, step).isLessThan(previous);
        previous = spark.at().y();
        double side = Math.signum(spark.at().x() - origin.x());
        if (sign != 0 && side != sign) {
          bends++;
        }
        sign = side;
      }
      assertThat(bends).as("mote %d changes side", index).isPositive();
      assertThat(origin.y() - storm.spark(index, birth + 5.9).at().y()).isBetween(0.5, 0.6);
      assertThat(storm.spark(index, birth + 6.5).size()).isZero();
    }
    for (int index : new int[]{1, 2}) {
      for (int step = 1; step < 10; step++) {
        assertThat(storm.spark(index, 4 * index + step)).isEqualTo(spray.spark(index, 4 * index + step));
      }
    }
    for (int tick = 0; tick < 28; tick++) {
      assertThat(storm.thickness(tick, 2)).isEqualTo(spray.thickness(tick, 2));
      assertThat(storm.trailPoint(tick, 2)).isEqualTo(spray.trailPoint(tick, 2));
      assertThat(storm.spark(0, tick)).isEqualTo(spray.spark(0, tick));
    }
  }

  @Test
  void tamingFlourishesTrailATautThreadLikeALead() {
    Id taming = Id.adapt("taming");
    for (int rank = 1; rank <= 30; rank++) {
      assertThat(ProgressMagic.LEVEL_UP.flights(taming, rank)).extracting(Flight::wake).containsOnly(Wake.THREAD);
    }
    assertThat(ProgressMagic.MASTERWORK.flights(taming, 1)).extracting(Flight::wake).containsOnly(Wake.THREAD);
  }
}
