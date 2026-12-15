package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Pickaxe, second ability: Deep Water Core keeps Deep Core's speed on flooded deepslate. */
class DeepWaterCoreTest {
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
  void swingingAtDeepslateUnderwaterBoostsMining() {
    DeepWaterCore ability = sea.ability(AbilitySlot.SECOND, 1, DeepWaterCore.class);
    sea.bench.upgrade("pickaxe", Earthshaker.class, 1);
    sea.inWater(false);

    swing();

    assertThat(boost(ability)).isNotNull();
    assertThat(sea.bench.platform.fx().particles()).anySatisfy(particle -> {
      assertThat(particle.spec()).isEqualTo(Particles.BUBBLE);
      assertThat(particle.viewer()).isEqualTo(sea.bench.player);
      assertThat(particle.y()).isGreaterThan(SignatureBench.Y + 1D);
    });
  }

  @Test
  void onDryLandNothingIsAdded() {
    DeepWaterCore ability = sea.ability(AbilitySlot.SECOND, 3, DeepWaterCore.class);
    sea.bench.upgrade("pickaxe", Earthshaker.class, 1);

    swing();

    assertThat(boost(ability)).isNull();
  }

  private void swing() {
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250));
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("deepslate"));
    sea.bench.adapt.post(new BlockDamageEvent(sea.bench.player, sea.bench.world.blockAt(pos), sea.bench.player.inventory().mainHand(), false));
  }

  private AttributeMod boost(DeepWaterCore ability) {
    return sea.bench.player.modifier(Attributes.BLOCK_BREAK_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "deep-water-core"));
  }
}
