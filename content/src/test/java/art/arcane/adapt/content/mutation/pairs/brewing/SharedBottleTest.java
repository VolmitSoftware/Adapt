package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Taming, second ability: Shared Bottle shares a drunk brew with nearby pets. */
class SharedBottleTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillTaming.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aNearbyPetGetsAQuarterOfTheSwiftnessAtTheFirstLevel() {
    bench.ability("brewing", "taming", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "taming", AbilitySlot.SECOND, SharedBottle.class);
    FakeLiving wolf = BrewTestKit.pet(bench, 3.5D);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(wolf.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(900);
  }

  @Test
  void theTopLevelReachesEightBlocksForHalfTheLength() {
    bench.ability("brewing", "taming", AbilitySlot.SECOND, 3);
    FakeLiving wolf = BrewTestKit.pet(bench, 7.5D);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(wolf.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(1800);
  }

  @Test
  void aHarmfulBrewIsNotShared() {
    bench.ability("brewing", "taming", AbilitySlot.SECOND, 3);
    FakeLiving wolf = BrewTestKit.pet(bench, 2.5D);

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));

    assertThat(wolf.effect(BrewTestKit.POISON)).isNull();
  }
}
