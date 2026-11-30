package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Architect, first ability: Seeping Splash carries a splash through the blocks you placed. */
class SeepingSplashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillArchitect.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private BlockRef place(int x, int y, int z, String type) {
    BlockRef block = bench.world.set(x, y, z, type).blockAt(x, y, z);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        FakeItem.of(type), Hand.MAIN_HAND));
    return block;
  }

  @Test
  void aSplashOnYourWallReachesAMobAtItsFarEndForHalfTheLength() {
    bench.ability("brewing", "architect", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "architect", AbilitySlot.FIRST, SeepingSplash.class);
    for (int x = 2; x <= 9; x++) {
      place(x, SignatureBench.Y, 3, "stone");
    }
    FakeLiving zombie = MutationKit.zombie(bench.world, 9.5D, SignatureBench.Y, 4.5D);

    hit(bench.world.blockAt(2, SignatureBench.Y, 3), BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 450, 0));
  }

  @Test
  void theFirstLevelStopsAfterEightBlocksButTheTopReachesTwentyFour() {
    bench.ability("brewing", "architect", AbilitySlot.FIRST, 3);
    for (int x = 2; x <= 20; x++) {
      place(x, SignatureBench.Y, 3, "stone");
    }
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 4.5D);

    hit(bench.world.blockAt(2, SignatureBench.Y, 3), BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 900, 0));
  }

  @Test
  void aBlockYouDidNotPlaceKeepsTheSplashToItself() {
    bench.ability("brewing", "architect", AbilitySlot.FIRST, 3);
    for (int x = 2; x <= 9; x++) {
      bench.world.set(x, SignatureBench.Y, 3, "stone");
    }
    FakeLiving zombie = MutationKit.zombie(bench.world, 9.5D, SignatureBench.Y, 4.5D);

    hit(bench.world.blockAt(2, SignatureBench.Y, 3), BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  private void hit(BlockRef block, ItemRef potion) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), block.center());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.adapt.post(new ProjectileHitEvent(thrown, null, block, BlockFace.UP));
  }
}
