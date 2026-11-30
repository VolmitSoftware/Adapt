package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Tragoul, first ability: Grave Compost takes remains and globes into a Compost Cascade. */
class GraveCompostTest {
  private static final DataKey<Byte> GLOBE = DataKey.adapt("tragoul-globe", DataCodecs.BYTE);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void rottenFleshOnTheGroundFillsTheComposter() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    ItemEntityRef flesh = bench.world.dropItem(new Vec3(3.5D, SignatureBench.Y, 0.5D), new FakeItem(Id.minecraft("rotten_flesh"), 4));

    HerbalismG4Tests.click(bench, composter);

    assertThat(flesh.isValid()).isFalse();
    assertThat(HerbalismG4Parts.level(composter)).isPositive();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelUsesItsOwnStagesPerGlobe() {
    learn(3);
    bench.handler("herbalism", "tragoul", AbilitySlot.FIRST, GraveCompost.class).getConfig().stagesPerGlobeByLevel =
        new int[]{1, 2, 3};
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.world.set(new BlockPos(3, SignatureBench.Y, 2), FakeBlockState.of("wheat").with("age", "0"));
    globe();

    HerbalismG4Tests.click(bench, composter);

    assertThat(bench.world.blockAt(3, SignatureBench.Y, 2).state().age()).isEqualTo(3);
  }

  @Test
  void theFirstLevelGrowsOneStagePerGlobe() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.world.set(new BlockPos(3, SignatureBench.Y, 2), FakeBlockState.of("wheat").with("age", "0"));
    globe();

    HerbalismG4Tests.click(bench, composter);

    assertThat(bench.world.blockAt(3, SignatureBench.Y, 2).state().age()).isEqualTo(1);
  }

  private void learn(int level) {
    bench.ability("herbalism", "tragoul", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "tragoul", AbilitySlot.FIRST, GraveCompost.class)).isNotNull();
    bench.upgrade("herbalism", HarvestMoon.class, 3);
  }

  private void globe() {
    ItemEntityRef globe = bench.world.dropItem(new Vec3(3.5D, SignatureBench.Y, 0.5D), new FakeItem(Id.minecraft("snowball"), 1));
    globe.data().set(GLOBE, (byte) 1);
  }
}
