package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Crafting, first ability: Unworn Edge rewinds off hand wear with stored time. */
class UnwornEdgeTest {
  @TempDir
  Path data;

  @Test
  void theAirUseThatFollowsABottleClickOnACalfMendsNothing() {
    bench.ability("chronos", "crafting", AbilitySlot.FIRST, 1);
    WatchBench.learnTimeLord(bench);
    worn(100);
    AuraBench.bottle(bench, 100D);

    AuraBench.clickCalf(bench);
    double afterCalf = AuraBench.stored(bench);
    bench.advance(1);
    AuraBench.use(bench, null);

    assertThat(afterCalf).isLessThan(100D);
    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(100);
    assertThat(AuraBench.stored(bench)).isEqualTo(afterCalf);
  }

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachStoredSecondGivesBackFourPercent() {
    bench.ability("chronos", "crafting", AbilitySlot.FIRST, 1);
    WatchBench.learnTimeLord(bench);
    ItemRef pick = worn(100);
    AuraBench.bottle(bench, 5D);

    AuraBench.use(bench, null);

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(50);
    assertThat(AuraBench.stored(bench)).isCloseTo(0D, within(1.0E-6D));
  }

  @Test
  void oneUseRestoresAtMostHalfAtTheFirstLevel() {
    bench.ability("chronos", "crafting", AbilitySlot.FIRST, 1);
    WatchBench.learnTimeLord(bench);
    worn(200);
    AuraBench.bottle(bench, 1000D);

    AuraBench.use(bench, null);

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(200 - 125);
  }

  @Test
  void aBareOffHandSpendsNothing() {
    bench.ability("chronos", "crafting", AbilitySlot.FIRST, 3);
    WatchBench.learnTimeLord(bench);
    AuraBench.bottle(bench, 100D);

    AuraBench.use(bench, null);

    assertThat(AuraBench.stored(bench)).isEqualTo(100D);
  }

  private ItemRef worn(int damage) {
    ItemRef pick = FakeItem.tool("iron_pickaxe", 250);
    pick.setDamage(damage);
    bench.player.inventory().setOffHand(pick);
    return bench.player.inventory().offHand();
  }
}
