package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Enchanting, second ability: Unworked Iron wipes prior work cost. */
class UnworkedIronTest {
  @TempDir
  Path data;

  @Test
  void theBlockUseThatFollowsABottleClickOnACalfBottlesNoAnvil() {
    bench.ability("chronos", "enchanting", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    AuraBench.bottle(bench, 100D);

    AuraBench.clickCalf(bench);
    double afterCalf = AuraBench.stored(bench);
    bench.advance(1);
    AuraBench.use(bench, anvil());

    assertThat(afterCalf).isLessThan(100D);
    assertThat(AuraBench.stored(bench)).isEqualTo(afterCalf);
  }

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBottledAnvilCapsTheNextJobsCost() {
    bench.ability("chronos", "enchanting", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    AuraBench.bottle(bench, 100D);

    AuraBench.use(bench, anvil());

    assertThat(AuraBench.stored(bench)).isEqualTo(40D);
    assertThat(prepare(30).repairCost()).isEqualTo(5);
  }

  @Test
  void withoutTheBottleTheCostStays() {
    bench.ability("chronos", "enchanting", AbilitySlot.SECOND, 3);

    assertThat(prepare(30).repairCost()).isGreaterThan(5);
  }

  private BlockRef anvil() {
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("anvil"));
    return bench.world.blockAt(1, SignatureBench.Y, 0);
  }

  private PrepareAnvilEvent prepare(int cost) {
    return bench.adapt.post(new PrepareAnvilEvent(bench.player, InventoryKind.ANVIL, List.of(FakeItem.tool("iron_sword", 250)),
        FakeItem.tool("iron_sword", 250), "", cost));
  }
}
