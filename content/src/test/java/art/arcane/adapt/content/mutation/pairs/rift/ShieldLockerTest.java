package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Blocking, second ability: Shield Locker replaces a broken shield from the ender chest. */
class ShieldLockerTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBrokenShieldIsReplacedFromTheEnderChestNextTick() {
    bench.ability("rift", "blocking", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "blocking", AbilitySlot.SECOND, ShieldLocker.class)).isNotNull();
    bench.player.enderChest().addItem(FakeItem.tool(SHIELD, 336));

    breakShield();

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(SHIELD);
    assertThat(bench.player.enderChest().contains(SHIELD, 1)).isFalse();
  }

  @Test
  void nothingMovesWithoutASpareShield() {
    bench.ability("rift", "blocking", AbilitySlot.SECOND, 3);

    breakShield();

    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void anotherBrokenToolLeavesTheChestAlone() {
    bench.ability("rift", "blocking", AbilitySlot.SECOND, 3);
    bench.player.enderChest().addItem(FakeItem.tool(SHIELD, 336));

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.tool("iron_pickaxe", 250)));
    bench.advance(1);

    assertThat(bench.player.enderChest().contains(SHIELD, 1)).isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsTheSpareInTheChest() {
    bench.kit.mutate("rift", "blocking");
    bench.player.enderChest().addItem(FakeItem.tool(SHIELD, 336));

    breakShield();

    assertThat(bench.player.enderChest().contains(SHIELD, 1)).isTrue();
  }

  private void breakShield() {
    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.tool(SHIELD, 336)));
    bench.advance(1);
  }
}
