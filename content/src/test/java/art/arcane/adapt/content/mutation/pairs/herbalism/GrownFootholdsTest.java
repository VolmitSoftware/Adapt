package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Agility, third ability: Grown Footholds grows vines down the wall you cling to. */
class GrownFootholdsTest {
  private static final Id VINE = Id.minecraft("vine");

  @TempDir
  Path data;

  private SignatureBench bench;
  private GrownFootholds footholds;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAgility.class));
    for (int y = 60; y <= 80; y++) {
      bench.world.set(new BlockPos(1, y, 0), FakeBlockState.of("stone"));
    }
    bench.player.moveTo(new Loc(bench.world, 0.5D, 75D, 0.5D));
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void clingingToAWallGrowsFourVinesBelowYou() {
    learn(1);

    footholds.onTick();

    assertThat(vines()).isEqualTo(4);
    assertThat(bench.world.blockAt(0, 75, 0).state().property("east")).isEqualTo("true");
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelGrowsEight() {
    learn(3);

    footholds.onTick();

    assertThat(vines()).isEqualTo(8);
  }

  @Test
  void fallingPastTheWallGrowsNothing() {
    learn(3);
    bench.player.setVelocity(new Vec3(0D, -1D, 0D));

    footholds.onTick();

    assertThat(vines()).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "agility", AbilitySlot.THIRD, level);
    footholds = bench.handler("herbalism", "agility", AbilitySlot.THIRD, GrownFootholds.class);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    bench.upgrade("agility", Skyrunner.class, 1);
  }

  private int vines() {
    int vines = 0;
    for (int y = 60; y <= 80; y++) {
      vines += bench.world.blockAt(0, y, 0).type().equals(VINE) ? 1 : 0;
    }
    return vines;
  }
}
