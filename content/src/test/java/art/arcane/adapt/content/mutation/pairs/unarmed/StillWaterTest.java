package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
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

/** Unarmed leading Brewing, second ability: Still Water runs harmful effects out while meditating. */
class StillWaterTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBrewing.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private StillWater learn(int level) {
    bench.ability("unarmed", "brewing", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "brewing", AbilitySlot.SECOND, StillWater.class);
  }

  @Test
  void poisonRunsOutHalfAgainAsFastAtTheFirstLevel() {
    StillWater water = learn(1);
    moves.meditate();
    bench.player.addEffect(EffectInstance.of(Id.minecraft("poison"), 200, 0));

    water.onTick();

    assertThat(bench.player.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(190);
  }

  @Test
  void theTopLevelRunsItOutTwoAndAHalfTimesAsFast() {
    StillWater water = learn(3);
    moves.meditate();
    bench.player.addEffect(EffectInstance.of(Id.minecraft("wither"), 200, 0));

    water.onTick();

    assertThat(bench.player.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(170);
  }

  @Test
  void beneficialEffectsAreLeftAlone() {
    StillWater water = learn(3);
    moves.meditate();
    bench.player.addEffect(EffectInstance.of(Id.minecraft("speed"), 200, 0));

    water.onTick();

    assertThat(bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(200);
  }
}
