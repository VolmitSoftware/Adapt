package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Agility, first ability: Chimney Climb lifts you as you cut upward. */
class ChimneyClimbTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAgility.class));
    bench.kit.mutate("pickaxe", "agility");
    PickaxeKit.pickaxe(bench);
    bench.upgrade("agility", Skyrunner.class, 1);
    bench.player.setSneaking(true);
    bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void miningAboveWhileClingingLiftsYou() {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.FIRST, 1);

    bench.breakBlock(bench.world.set(0, SignatureBench.Y + 2, 0, "stone").blockAt(0, SignatureBench.Y + 2, 0));

    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void miningBesideYouLiftsNothing() {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.FIRST, 3);

    bench.breakBlock(bench.world.set(1, SignatureBench.Y, 0, "stone").blockAt(1, SignatureBench.Y, 0));

    assertThat(bench.player.velocity().y()).isZero();
  }
}
