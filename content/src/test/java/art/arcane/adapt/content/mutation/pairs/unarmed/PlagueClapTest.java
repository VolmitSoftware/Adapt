package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Unarmed leading Tragoul, third ability: Plague Clap spreads Poison and Wither. */
class PlagueClapTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillTragOul.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PlagueClap learn(int level) {
    bench.ability("unarmed", "tragoul", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "tragoul", AbilitySlot.THIRD, PlagueClap.class);
  }

  @Test
  void aClapSpreadsHalfThePoisonAtTheFirstLevel() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("poison"), 100, 0));
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);

    moves.clap();

    assertThat(other.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(50);
  }

  @Test
  void theTopLevelSpreadsAllOfTheWither() {
    learn(3);
    zombie.addEffect(EffectInstance.of(Id.minecraft("wither"), 100, 1));
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);

    moves.clap();

    assertThat(other.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(100);
  }

  @Test
  void aCleanConeSpreadsNothing() {
    learn(3);
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);

    moves.clap();

    assertThat(other.hasEffect(Id.minecraft("poison"))).isFalse();
    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
