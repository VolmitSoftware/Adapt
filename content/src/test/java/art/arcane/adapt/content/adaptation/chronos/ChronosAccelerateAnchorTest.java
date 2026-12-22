package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The accelerate dial sits on the station's top face, not inside the block. */
class ChronosAccelerateAnchorTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<AdaptEffectEvent> auras = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && ChronosCues.AURA.equals(event.cue())) {
        auras.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFurnaceDialLiesOnItsTopFace() {
    bench.world.set(4, 61, 4, "furnace");

    ChronosAccelerate.stationFx(owner(), bench.world, 4, 61, 4, true, bench.player);

    assertThat(auras).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.location().y()).isCloseTo(62.0D, within(1.0E-9D)));
  }

  @Test
  void aBrewingStandDialLiesOnItsShorterTop() {
    bench.world.set(4, 61, 4, "brewing_stand");

    ChronosAccelerate.stationFx(owner(), bench.world, 4, 61, 4, false, bench.player);

    assertThat(auras).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.location().y()).isCloseTo(61.875D, within(1.0E-9D)));
  }

  @Test
  void stationHeightsFollowTheBlockShape() {
    assertThat(ChronosAccelerate.stationTop(Id.minecraft("smoker"))).isEqualTo(1.0D);
    assertThat(ChronosAccelerate.stationTop(Id.minecraft("soul_campfire"))).isEqualTo(0.4375D);
    assertThat(ChronosAccelerate.stationTop(Id.minecraft("stone"))).isEqualTo(1.0D);
  }

  @Test
  void theCropDialKeepsItsHeight() {
    ChronosAccelerate.cropFx(owner(), bench.world, 4, 61, 4, bench.player);

    assertThat(auras).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.location().y()).isCloseTo(61.9D, within(1.0E-9D)));
  }

  private ChronosAccelerate owner() {
    return (ChronosAccelerate) bench.registry.getAdaptation(ChronosAccelerate.ID);
  }
}
