package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Kinetics, first ability: Pain Ballast stores absorbed hits as fall for the next mace smash. */
class PainBallastTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillKinetics.class));
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    zombie = OverflowHealBench.zombie(bench, 1.5D, 0.5D);
    OverflowHealBench.bones(bench, 2);
    bench.player.holding(AdaptApi.platform().host().items().create(Id.minecraft("mace")));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAbsorbedHitAddsABlockOfFallToTheSmash() {
    bench.ability("tragoul", "kinetics", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    assertThat(bench.handler("tragoul", "kinetics", AbilitySlot.FIRST, PainBallast.class)).isNotNull();
    OverflowHealBench.struck(bench, zombie, 8D);
    bench.player.setFallDistance(2F);

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(14D);
    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void theTopLevelStoresMoreFall() {
    bench.ability("tragoul", "kinetics", AbilitySlot.FIRST, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    OverflowHealBench.struck(bench, zombie, 8D);
    bench.player.setFallDistance(2F);

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(16D);
  }

  @Test
  void aHitFromTheGroundKeepsTheBallast() {
    bench.ability("tragoul", "kinetics", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    OverflowHealBench.struck(bench, zombie, 8D);

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
    bench.player.setFallDistance(2F);
    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isEqualTo(14D);
  }

  @Test
  void theSmashCurveMatchesTheMace() {
    assertThat(PainBallast.smashDamage(3D)).isEqualTo(12D);
    assertThat(PainBallast.smashDamage(8D)).isEqualTo(22D);
    assertThat(PainBallast.smashDamage(10D)).isEqualTo(24D);
  }
}
