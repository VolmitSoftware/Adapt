package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Pickaxe, second ability: Acid Flask eats rock where a harmful splash lands. */
class AcidFlaskTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillPickaxes.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }
  @Test
  void aHarmfulSplashOnOreBreaksFourBlocksAndDropsTheOre() {
    bench.ability("brewing", "pickaxe", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "pickaxe", AbilitySlot.SECOND, AcidFlask.class);
    bench.player.inventory().setItem(3, FakeItem.tool("iron_pickaxe", 250));
    rock();

    hit(bench.world.blockAt(4, 60, 4), BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));

    assertThat(eaten()).isEqualTo(4);
    assertThat(bench.count(Id.minecraft("iron_ore"))).isEqualTo(1);
  }

  @Test
  void theTopLevelEatsSixteenBlocks() {
    bench.ability("brewing", "pickaxe", AbilitySlot.SECOND, 3);
    bench.player.inventory().setItem(3, FakeItem.tool("iron_pickaxe", 250));
    rock();

    hit(bench.world.blockAt(4, 60, 4), BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));

    assertThat(eaten()).isEqualTo(16);
  }

  @Test
  void withoutAPickaxeInTheHotbarTheRockStays() {
    bench.ability("brewing", "pickaxe", AbilitySlot.SECOND, 3);
    rock();

    hit(bench.world.blockAt(4, 60, 4), BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));

    assertThat(eaten()).isZero();
  }

  private void rock() {
    for (int x = 2; x <= 6; x++) {
      for (int z = 2; z <= 6; z++) {
        bench.world.set(x, 60, z, "stone");
      }
    }
    bench.world.set(4, 60, 4, "iron_ore");
  }

  private int eaten() {
    int air = 0;
    for (int x = 2; x <= 6; x++) {
      for (int z = 2; z <= 6; z++) {
        air += bench.world.blockAt(x, 60, z).isAir() ? 1 : 0;
      }
    }
    return air;
  }

  private void hit(BlockRef block, ItemRef potion) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), block.center());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.adapt.post(new ProjectileHitEvent(thrown, null, block, BlockFace.UP));
  }
}
