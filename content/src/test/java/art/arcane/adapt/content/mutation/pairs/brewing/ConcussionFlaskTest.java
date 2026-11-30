package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Kinetics, first ability: Concussion Flask throws mobs near your splash. */
class ConcussionFlaskTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillKinetics.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSplashThrowsANearbyMobAwayAndUp() {
    bench.ability("brewing", "kinetics", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "kinetics", AbilitySlot.FIRST, ConcussionFlask.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")),
        new Loc(bench.world, 5.5D, SignatureBench.Y, 0.5D));

    assertThat(zombie.velocity().x()).isGreaterThan(0D);
    assertThat(zombie.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void theFirstLevelReachesTwoBlocksButTheTopFour() {
    bench.ability("brewing", "kinetics", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 9D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")),
        new Loc(bench.world, 5.5D, SignatureBench.Y, 0.5D));

    assertThat(zombie.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void yourPetStaysPut() {
    bench.ability("brewing", "kinetics", AbilitySlot.FIRST, 3);
    FakeLiving wolf = BrewTestKit.pet(bench, 6.5D);

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")),
        new Loc(bench.world, 5.5D, SignatureBench.Y, 0.5D));

    assertThat(wolf.velocity().lengthSquared()).isZero();
  }
}
