package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Swords, first ability: Cutting Splash bleeds splashed targets and marks them for an execute. */
class CuttingSplashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillSwords.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aHarmfulSplashBleedsTheTargetAndTheNextSwordHitGetsTheExecuteBonus() {
    bench.ability("brewing", "swords", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "swords", AbilitySlot.FIRST, CuttingSplash.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.advance(20);

    assertThat(zombie.damageTaken()).isGreaterThan(0D);
    bench.player.holding(FakeItem.of("iron_sword"));
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isGreaterThan(4D);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void theTopLevelMarksThreeHits() {
    bench.ability("brewing", "swords", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.player.holding(FakeItem.of("iron_sword"));

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isGreaterThan(4D);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isGreaterThan(4D);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isGreaterThan(4D);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void aHelpfulSplashCutsNothing() {
    bench.ability("brewing", "swords", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), zombie.location(), zombie);
    bench.advance(20);
    bench.player.holding(FakeItem.of("iron_sword"));

    assertThat(zombie.damageTaken()).isZero();
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }
}
