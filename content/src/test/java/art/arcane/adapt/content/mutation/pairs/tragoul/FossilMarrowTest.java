package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Discovery, third ability: Fossil Marrow makes bone globes and dug up bones worth more bones. */
class FossilMarrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillDiscovery.class));
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCollectedBoneGlobeIsWorthTwoBonesAtTheFirstLevel() {
    bench.ability("tragoul", "discovery", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 1);
    assertThat(bench.handler("tragoul", "discovery", AbilitySlot.THIRD, FossilMarrow.class)).isNotNull();

    collect(globe("snowball"));

    assertThat(bench.count(MarrowSpends.BONE)).isEqualTo(2);
  }

  @Test
  void aBloodGlobeOrAGlobeStillLyingThereGivesNoBones() {
    bench.ability("tragoul", "discovery", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 1);
    collect(globe("magma_cream"));
    FakeItemEntity lying = globe("snowball");
    bench.adapt.post(new EntityPickupItemEvent(bench.player, lying, 0));

    assertThat(bench.count(MarrowSpends.BONE)).isZero();
  }

  @Test
  void bonesArchaeologistDigsUpAreWorthMoreAtTheTopLevel() {
    bench.ability("tragoul", "discovery", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 1);
    OverflowHealBench.learn(bench, "discovery", DiscoveryArchaeologist.class, 1);
    bench.world.set(new BlockPos(2, SignatureBench.Y, 2), FakeBlockState.of("sand"));

    bench.adapt.post(new BlockBrushEvent(bench.player, bench.world.blockAt(2, SignatureBench.Y, 2), FakeBlockState.of("sand")));
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, 2));
    bench.advance(1);

    assertThat(bench.count(MarrowSpends.BONE)).isEqualTo(8);
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNoExtraBones() {
    bench.kit.mutate("tragoul", "discovery");
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 1);

    collect(globe("snowball"));

    assertThat(bench.count(MarrowSpends.BONE)).isZero();
  }

  private FakeItemEntity globe(String type) {
    FakeItemEntity globe = new FakeItemEntity(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D),
        AdaptApi.platform().host().items().create(Id.minecraft(type)));
    globe.data().set(TragoulBoneHarvest.GLOBE_KEY, (byte) 1);
    return globe;
  }

  private void collect(FakeItemEntity globe) {
    globe.remove();
    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe, 0));
  }
}
