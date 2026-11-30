package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Pickaxe, third ability: Prospector's Trident mines an ore the trident hits. */
class ProspectorsTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrownTridentMinesTheOreAndBringsItBack() {
    sea.ability(AbilitySlot.THIRD, 1, ProspectorsTrident.class);
    sea.bench.player.inventory().addItem(FakeItem.tool("iron_pickaxe", 250));
    BlockRef ore = ore();

    sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, ore, null));
    sea.bench.advance(10);

    assertThat(ore.type()).isEqualTo(Id.minecraft("air"));
    assertThat(sea.bench.count(Id.minecraft("iron_ore"))).isEqualTo(1);
  }

  @Test
  void withoutAPickaxeTheOreStays() {
    sea.ability(AbilitySlot.THIRD, 3, ProspectorsTrident.class);
    BlockRef ore = ore();

    sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, ore, null));

    assertThat(ore.type()).isEqualTo(Id.minecraft("iron_ore"));
  }

  @Test
  void stoneIsNotMined() {
    sea.ability(AbilitySlot.THIRD, 3, ProspectorsTrident.class);
    sea.bench.player.inventory().addItem(FakeItem.tool("iron_pickaxe", 250));
    BlockPos pos = new BlockPos(4, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("stone"));

    sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, sea.bench.world.blockAt(pos), null));

    assertThat(sea.bench.world.blockAt(pos).type()).isEqualTo(Id.minecraft("stone"));
  }

  private BlockRef ore() {
    BlockPos pos = new BlockPos(4, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("iron_ore"));
    return sea.bench.world.blockAt(pos);
  }
}
