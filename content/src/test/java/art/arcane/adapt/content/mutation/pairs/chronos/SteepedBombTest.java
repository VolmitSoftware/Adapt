package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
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

/** Chronos leading Brewing, second ability: Steeped Bomb steeps an off-hand potion into your field. */
class SteepedBombTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPEED = Id.minecraft("speed");

  @Test
  void pinnedMobsTakeTheHarmfulEffectAtHalfStrength() {
    learn(1);
    bench.player.inventory().setOffHand(potion(SLOWNESS, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance(1);

    assertThat(zombie.effect(SLOWNESS)).isNotNull();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isZero();
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void theTopLevelKeepsThePotionsFullStrength() {
    learn(3);
    bench.player.inventory().setOffHand(potion(SLOWNESS, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance(1);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aHelpfulEffectGoesToYouWhileYouStandInside() {
    learn(3);
    bench.player.inventory().setOffHand(potion(SPEED, 0));
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance(1);

    assertThat(bench.player.effect(SPEED)).isNotNull();
    assertThat(zombie.effect(SPEED)).isNull();
  }

  @Test
  void withoutAPotionTheFieldStaysPlain() {
    learn(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);

    bench.advance(1);

    assertThat(zombie.effect(SLOWNESS)).isNull();
  }

  private void learn(int level) {
    bench.ability("chronos", "brewing", AbilitySlot.SECOND, level);
    bench.handler("chronos", "brewing", AbilitySlot.SECOND, SteepedBomb.class);
  }

  private FakeItem potion(Id effect, int amplifier) {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, 600, amplifier))));
    return potion;
  }
}
