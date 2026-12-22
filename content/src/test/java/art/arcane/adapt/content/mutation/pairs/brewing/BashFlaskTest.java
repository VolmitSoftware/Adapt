package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Blocking, first ability: Bash Flask bursts a quarter-dose of your harmful brew on a bashed creature. */
class BashFlaskTest {
  private static final double Z = 0.5D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillBlocking.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aBashGivesTheBashedCreatureTheBrewOneLevelHigherAtFullLength() {
    flask(1);
    FakeLiving target = zombie(1.5D);
    FakeLiving pack = zombie(2.5D);

    bash(target);

    assertThat(target.effect(BrewTestKit.POISON).amplifier()).isEqualTo(1);
    assertThat(target.effect(BrewTestKit.POISON).durationTicks()).isEqualTo(900);
    assertThat(pack.effect(BrewTestKit.POISON).amplifier()).isZero();
    assertThat(BrewingDoses.opened(bench.player.inventory().item(0))).isTrue();
  }

  @Test
  void eachBashTakesOneQuarterSoTheFourthEmptiesTheBottle() {
    flask(3);
    for (int quarter = 0; quarter < 3; quarter++) {
      BrewingDoses.take(bench.player, BrewingDoses.find(bench.player, Brews::anyHarmful));
    }
    assertThat(bench.player.inventory().item(0).isEmpty()).isFalse();
    FakeLiving target = zombie(1.5D);

    bash(target);

    assertThat(target.effect(BrewTestKit.POISON).amplifier()).isEqualTo(1);
    assertThat(bench.player.inventory().item(0).isEmpty()).isTrue();
  }

  @Test
  void aBashedPlayerTakesTheBrewedLevel() {
    flask(1);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, SignatureBench.Y, Z);

    bash(rival);

    assertThat(rival.effect(BrewTestKit.POISON).amplifier()).isZero();
  }

  @Test
  void theFirstLevelBurstMissesACreatureThreeBlocksOut() {
    flask(1);
    FakeLiving target = zombie(1.5D);
    FakeLiving far = zombie(4.5D);

    bash(target);

    assertThat(far.hasEffect(BrewTestKit.POISON)).isFalse();
  }

  @Test
  void theTopLevelBurstReachesACreatureThreeBlocksOut() {
    flask(3);
    FakeLiving target = zombie(1.5D);
    FakeLiving far = zombie(4.5D);

    bash(target);

    assertThat(far.effect(BrewTestKit.POISON).amplifier()).isZero();
  }

  @Test
  void aSecondBashInsideTheCooldownDrawsNothing() {
    BashFlask flask = flask(1);
    bash(zombie(1.5D));
    FakeLiving second = zombie(11.5D);

    bash(second);

    assertThat(second.hasEffect(BrewTestKit.POISON)).isFalse();
    assertThat(bench.ready(flask)).isFalse();
  }

  @Test
  void theCooldownShortensFromFourSecondsToTwo() {
    BashFlask flask = flask(1);

    assertThat(flask.cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(flask.cooldownMillis(2)).isEqualTo(3_000L);
    assertThat(flask.cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void aBrewSomeoneElseMadeOrAHelpfulOneIsAPlainBash() {
    flask(1);
    FakePlayer other = bench.platform.player("Other", 20D, SignatureBench.Y, Z);
    bench.player.inventory().setItem(0, BrewTestKit.brewed(other, Potions.Type.SPLASH, "poison"));
    bench.player.inventory().setItem(1, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "regeneration"));
    FakeLiving target = zombie(1.5D);

    bash(target);

    assertThat(target.hasEffect(BrewTestKit.POISON)).isFalse();
    assertThat(target.hasEffect(BrewTestKit.REGENERATION)).isFalse();
    assertThat(BrewingDoses.opened(bench.player.inventory().item(1))).isFalse();
  }

  @Test
  void aPlayerWhereFightingIsOffIsNotDosedAndKeepsTheBottleWhole() {
    flask(1);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, SignatureBench.Y, Z);

    BrewTestKit.withoutPvp(() -> bash(rival));

    assertThat(rival.hasEffect(BrewTestKit.POISON)).isFalse();
    assertThat(BrewingDoses.opened(bench.player.inventory().item(0))).isFalse();
  }

  @Test
  void theBurstSendsItsColourAndRadius() {
    flask(2);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.BASH_FLASK);

    bash(zombie(1.5D));

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().number("radius", 0D)).isEqualTo(3D);
    assertThat(cues.getFirst().args().color("color", null)).isEqualTo(Rgb.of(0x87A363));
  }

  private BashFlask flask(int level) {
    bench.ability("brewing", "blocking", AbilitySlot.FIRST, level);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison");
    bench.player.inventory().setItem(0, potion);
    return bench.handler("brewing", "blocking", AbilitySlot.FIRST, BashFlask.class);
  }

  private FakeLiving zombie(double x) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, Z);
  }

  private void bash(LivingRef target) {
    BashLanded.post(bench.player, target, BashLanded.Source.BULWARK_BASH);
  }
}
