package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** Discovery leading Excavation, third ability: Earthen Armor counts soft ground as stone in your own shaft. */
class EarthenArmorTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private EarthenArmor armor;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillExcavation.class));
    bench.platform.items().hardness("stone", 1.5F, 6F).hardness("dirt", 0.5F, 0.5F);
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        for (int y = -3; y <= 3; y++) {
          bench.world.set(new BlockPos(x, SignatureBench.Y + y, z), FakeBlockState.of("dirt"));
        }
      }
    }
    bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of("air"));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 0), FakeBlockState.of("air"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShaftYouDugArmorsYou() {
    learn(1);
    dig();

    assertThat(refresh()).isPositive();
  }

  @Test
  void theTopLevelCountsSoftGroundAsFullStone() {
    learn(1);
    dig();
    double low = refresh();
    bench.kit.learn("discovery", "excavation", AbilitySlot.THIRD, 3);

    assertThat(refresh()).isGreaterThan(low);
  }

  @Test
  void groundYouDidNotDigGivesNothing() {
    learn(3);

    assertThat(refresh()).isZero();
  }

  private void learn(int level) {
    bench.ability("discovery", "excavation", AbilitySlot.THIRD, level);
    armor = bench.handler("discovery", "excavation", AbilitySlot.THIRD, EarthenArmor.class);
  }

  private void dig() {
    for (int y = 2; y < 6; y++) {
      bench.world.set(new BlockPos(0, SignatureBench.Y + y, 0), FakeBlockState.of("dirt"));
      bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y + y, 0));
    }
  }

  private double refresh() {
    armor.update(bench.player);
    bench.advance(1);
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(armor.getId().toString(), "armor"));
    return mod == null ? 0D : mod.amount();
  }
}
