package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Herbalism, third ability: Rooted Stand strengthens Hunter's Resistance on growing ground. */
class RootedStandTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitOnGrassGivesResistanceOneLevelHigherAndAQuarterLonger() {
    hunter.learn(AbilitySlot.THIRD, 1);
    EffectInstance plain = resistanceOn("stone");

    EffectInstance rooted = resistanceOn("grass_block");

    assertThat(rooted.amplifier()).isEqualTo(plain.amplifier() + 1);
    assertThat(rooted.durationTicks()).isEqualTo((int) Math.round(plain.durationTicks() * 1.25D));
  }

  @Test
  void theTopLevelDoublesIt() {
    hunter.learn(AbilitySlot.THIRD, 3);
    EffectInstance plain = resistanceOn("stone");

    assertThat(resistanceOn("moss_block").durationTicks()).isEqualTo(plain.durationTicks() * 2);
  }

  @Test
  void aHitWhileAlreadyResistingAddsNothing() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("grass_block"));
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    int first = hunter.bench.player.effect(HunterKit.RESISTANCE).durationTicks();

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.effect(HunterKit.RESISTANCE).durationTicks()).isEqualTo(first);
  }

  private EffectInstance resistanceOn(String ground) {
    hunter.bench.player.removeEffect(HunterKit.RESISTANCE);
    hunter.bench.player.removeEffect(Id.minecraft("hunger"));
    hunter.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(ground));
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    return hunter.bench.player.effect(HunterKit.RESISTANCE);
  }
}
