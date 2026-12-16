package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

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

    assertThat(lantern()).isTrue();

    assertThat(sea.dropped("sea_lantern")).isEqualTo(1);
    assertThat(sea.dropped("prismarine_crystals")).isZero();
  }

  @Test
  void aLanternAlreadyCollectedByAnotherAbilityDoesNotDropTwice() {
    sea.ability(AbilitySlot.SECOND, 2, ReefBreaker.class);
    sea.inWater(false);
    sea.bench.adapt.bus().register(this, BlockDropItemEvent.class, EventPriority.HIGH, e -> {
      for (var drop : e.items()) {
        sea.bench.player.inventory().addItem(drop.item().copy());
      }
      e.items().clear();
    });

    assertThat(lantern()).isTrue();

    assertThat(sea.bench.count(Id.minecraft("prismarine_crystals"))).isEqualTo(3);
    assertThat(sea.dropped("sea_lantern")).isZero();
  }

  @Test
  void anAlreadyWholeDoubleSlabKeepsBothHalves() {
    sea.ability(AbilitySlot.SECOND, 2, ReefBreaker.class);
    sea.inWater(false);
    Id slab = Id.minecraft("prismarine_slab");
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("prismarine_slab").with("type", "double"));
    sea.bench.world.drops(slab, List.of(new FakeItem(slab, 2)));

    assertThat(sea.bench.platform.protection().attemptBreak(sea.bench.player, sea.bench.world.blockAt(pos))).isTrue();

    assertThat(sea.dropped("prismarine_slab")).isEqualTo(2);
  }

  @Test
  void theFirstLevelKeepsTheUsualDrops() {
    sea.ability(AbilitySlot.SECOND, 1, ReefBreaker.class);
    sea.inWater(false);

    assertThat(lantern()).isTrue();

    assertThat(sea.dropped("sea_lantern")).isZero();
    assertThat(sea.dropped("prismarine_crystals")).isEqualTo(3);
  }

  @Test
  void aBreakCancelledAfterAdaptKeepsTheLanternAndDropsNothing() {
    sea.ability(AbilitySlot.SECOND, 3, ReefBreaker.class);
    sea.inWater(false);
    sea.bench.adapt.bus().register(this, BlockBreakEvent.class, EventPriority.HIGHEST, false,
        (BlockBreakEvent e) -> e.setCancelled(true));

    assertThat(lantern()).isFalse();
    assertThat(lantern()).isFalse();

    assertThat(sea.bench.world.blockAt(1, SignatureBench.Y, 0).type()).isEqualTo(Id.minecraft("sea_lantern"));
    assertThat(sea.dropped("sea_lantern")).isZero();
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

  /** Breaks a sea lantern as a server does: the break event, then the vanilla crystals through the drop event. */
  private boolean lantern() {
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("sea_lantern"));
    sea.bench.world.drops(Id.minecraft("sea_lantern"), List.of(new FakeItem(Id.minecraft("prismarine_crystals"), 3)));
    return sea.bench.platform.protection().attemptBreak(sea.bench.player, sea.bench.world.blockAt(pos));
  }
}
