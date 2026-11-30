package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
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

/** Seaborne leading Architect, second ability: Reef Breaker mines monument blocks faster and whole. */
class ReefBreakerTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillArchitect.class, "architect");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theSecondLevelDropsSeaLanternsWhole() {
    sea.ability(AbilitySlot.SECOND, 2, ReefBreaker.class);
    sea.inWater(false);

    BlockBreakEvent broken = lantern();

    assertThat(broken.dropItems()).isFalse();
    assertThat(sea.dropped("sea_lantern")).isEqualTo(1);
  }

  @Test
  void theFirstLevelKeepsTheUsualDrops() {
    sea.ability(AbilitySlot.SECOND, 1, ReefBreaker.class);
    sea.inWater(false);

    assertThat(lantern().dropItems()).isTrue();
  }

  @Test
  void swingsUnderwaterSpeedUpMining() {
    ReefBreaker ability = sea.ability(AbilitySlot.SECOND, 1, ReefBreaker.class);
    sea.inWater(false);
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("prismarine"));

    sea.bench.adapt.post(new BlockDamageEvent(sea.bench.player, sea.bench.world.blockAt(pos), FakeItem.empty(), false));

    assertThat(sea.bench.player.modifier(Attributes.BLOCK_BREAK_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "reef-breaker"))).isNotNull();
  }

  private BlockBreakEvent lantern() {
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("sea_lantern"));
    return sea.bench.breakBlock(sea.bench.world.blockAt(pos));
  }
}
