package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Kinetics, first ability: Drop Shaft breaks each next block as you fall onto it. */
class DropShaftTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillKinetics.class));
    bench.kit.mutate("pickaxe", "kinetics");
    PickaxeKit.pickaxe(bench);
    for (int y = 50; y <= 60; y++) {
      bench.world.set(0, y, 0, "stone");
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void landingOnTheNextBlockBreaksIt() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.FIRST, 1);

    digDown();

    assertThat(bench.world.blockAt(0, 59, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 58, 0).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void theShaftStopsAboveLava() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.FIRST, 3);
    bench.world.set(0, 58, 0, "lava");

    digDown();

    assertThat(bench.world.blockAt(0, 59, 0).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void withoutTheAbilityTheNextBlockStays() {

    digDown();

    assertThat(bench.world.blockAt(0, 59, 0).type()).isEqualTo(Id.minecraft("stone"));
  }

  private void digDown() {
    bench.breakBlock(bench.world.blockAt(0, 60, 0));
    bench.world.blockAt(0, 60, 0).setType(Id.minecraft("air"), false);
    bench.player.moveTo(new Loc(bench.world, 0.5D, 60D, 0.5D));
    bench.advance(4);
  }
}
