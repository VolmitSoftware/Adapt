package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Nether, second ability: Basalt Armor counts nether rock as hard rock. */
class BasaltArmorTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillNether.class));
    bench.platform.items().hardness("deepslate", 3F, 6F).hardness("basalt", 1.25F, 4.2F).hardness("blackstone", 1.5F, 6F);
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("basalt"));
        bench.world.set(new BlockPos(x, SignatureBench.Y + 2, z), FakeBlockState.of("blackstone"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void netherRockAddsArmor() {

    assertThat(armor(1)).isPositive();
  }

  @Test
  void theTopLevelCountsItHarder() {
    double low = armor(1);
    bench.kit.learn("discovery", "nether", AbilitySlot.SECOND, 3);

    assertThat(refresh()).isGreaterThan(low);
  }

  @Test
  void plainStoneAddsNothing() {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("stone"));
        bench.world.set(new BlockPos(x, SignatureBench.Y + 2, z), FakeBlockState.of("stone"));
      }
    }

    assertThat(armor(3)).isZero();
  }

  private double armor(int level) {
    bench.ability("discovery", "nether", AbilitySlot.SECOND, level);
    return refresh();
  }

  private double refresh() {
    BasaltArmor basalt = bench.handler("discovery", "nether", AbilitySlot.SECOND, BasaltArmor.class);
    basalt.update(bench.player);
    bench.advance(1);
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(basalt.getId().toString(), "armor"));
    return mod == null ? 0D : mod.amount();
  }
}
