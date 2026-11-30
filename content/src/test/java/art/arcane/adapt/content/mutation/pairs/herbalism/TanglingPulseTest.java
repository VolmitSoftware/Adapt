package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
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

/** Herbalism leading Swords, second ability: Tangling Pulse slows hostile mobs on grass while a sword is drawn. */
class TanglingPulseTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private TanglingPulse pulse;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillSwords.class));
    for (int x = -8; x <= 8; x++) {
      bench.world.set(new BlockPos(x, SignatureBench.Y - 1, 0), FakeBlockState.of("grass_block"));
    }
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aZombieOnGrassNearYouIsRootedAndSlowed() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    pulse.onTick();

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelReachesSixBlocks() {
    learn(1);
    FakeLiving far = MutationKit.zombie(bench.world, 5.8D, SignatureBench.Y, 0.5D);
    pulse.onTick();
    assertThat(far.hasEffect(SLOWNESS)).isFalse();

    bench.kit.learn("herbalism", "swords", AbilitySlot.SECOND, 3);
    pulse.onTick();

    assertThat(far.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void anEmptyHandRootsNothing() {
    learn(3);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    pulse.onTick();

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  private void learn(int level) {
    bench.ability("herbalism", "swords", AbilitySlot.SECOND, level);
    pulse = bench.handler("herbalism", "swords", AbilitySlot.SECOND, TanglingPulse.class);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }
}
