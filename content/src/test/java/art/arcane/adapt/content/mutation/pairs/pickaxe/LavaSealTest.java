package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Nether, third ability: Lava Seal makes you fire immune when you mine into lava. */
class LavaSealTest {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillNether.class));
    bench.kit.mutate("pickaxe", "nether");
    PickaxeKit.pickaxe(bench);
    bench.world.set(0, 62, 1, "stone").set(0, 62, 2, "lava");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void miningIntoLavaGivesThreeSecondsOfFireImmunity() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.THIRD, 1);

    bench.breakBlock(bench.world.blockAt(0, 62, 1));

    assertThat(bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(60);
  }

  @Test
  void miningAwayFromLavaGivesNothing() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.set(3, 62, 3, "stone").blockAt(3, 62, 3));

    assertThat(bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }
}
