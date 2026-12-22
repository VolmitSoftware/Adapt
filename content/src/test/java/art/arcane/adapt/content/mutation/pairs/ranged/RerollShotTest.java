package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Enchanting, third ability: Reroll Shot reshuffles enchanting offers with any arrow or bolt. */
class RerollShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private static final BlockPos TABLE = new BlockPos(0, SignatureBench.Y + 1, 6);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillEnchanting.class));
    archery = new Archery(bench);
    bench.world.set(TABLE, FakeBlockState.of("enchanting_table"));
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("lapis_lazuli"), 4));
    bench.player.setLevel(5);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullDrawIntoTheTableRerollsAndPays() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 1);
    archery.hitBlock(archery.loose(), TABLE, BlockFace.NORTH);

    assertThat(bench.player.level()).isEqualTo(4);
    assertThat(bench.count(Id.minecraft("lapis_lazuli"))).isEqualTo(3);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aHalfDrawnArrowIntoATableAlsoRerolls() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 3);

    archery.hitBlock(archery.loose(0.4F, new Vec3(0D, 0D, 1D)), TABLE, BlockFace.NORTH);

    assertThat(bench.player.level()).isEqualTo(4);
    assertThat(bench.count(Id.minecraft("lapis_lazuli"))).isEqualTo(3);
  }

  @Test
  void aCrossbowBoltIntoATableRerolls() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 1);
    bench.player.holding(new FakeItem(Id.minecraft("crossbow"), 1));

    archery.hitBlock(archery.loose(), TABLE, BlockFace.NORTH);

    assertThat(bench.player.level()).isEqualTo(4);
  }

  @Test
  void aTridentDoesNothing() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 3);
    FakeProjectile trident = bench.world.add(new FakeProjectile(Id.minecraft("trident"), bench.player.eyeLocation()));
    trident.setShooter(bench.player);
    bench.adapt.post(new ProjectileLaunchEvent(trident));

    archery.hitBlock(trident, TABLE, BlockFace.NORTH);

    assertThat(bench.player.level()).isEqualTo(5);
  }

  @Test
  void withoutLapisNothingIsPaidOrRerolled() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 1);
    bench.player.inventory().removeItem(Id.minecraft("lapis_lazuli"), 4);

    archery.hitBlock(archery.loose(), TABLE, BlockFace.NORTH);

    assertThat(bench.player.level()).isEqualTo(5);
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs 1 lapis and 1 levels"));
  }

  @Test
  void theCooldownStopsASecondShot() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 1);
    archery.hitBlock(archery.loose(), TABLE, BlockFace.NORTH);

    archery.hitBlock(archery.loose(), TABLE, BlockFace.NORTH);

    assertThat(bench.player.level()).isEqualTo(4);
    assertThat(bench.count(Id.minecraft("lapis_lazuli"))).isEqualTo(3);
  }

  @Test
  void aShotWithoutTheLevelsSaysWhatItNeeds() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 1);
    bench.player.setLevel(0);

    archery.hitBlock(archery.loose(), TABLE, BlockFace.NORTH);

    assertThat(bench.count(Id.minecraft("lapis_lazuli"))).isEqualTo(4);
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs 1 lapis and 1 levels"));
  }

  @Test
  void aTableBeyondReachIsNotRerolled() {
    bench.ability("ranged", "enchanting", AbilitySlot.THIRD, 1);
    BlockPos far = new BlockPos(0, SignatureBench.Y + 1, 12);
    bench.world.set(far, FakeBlockState.of("enchanting_table"));

    archery.hitBlock(archery.loose(), far, BlockFace.NORTH);

    assertThat(bench.player.level()).isEqualTo(5);
  }
}
