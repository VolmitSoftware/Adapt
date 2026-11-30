package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Pickaxe, third ability: Whetted Pick lets the ritual sharpen a pickaxe. */
class WhettedPickTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillPickaxes.class);
    swords.bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aPickaxeAtTheGrindstoneIsHonedForLevels() {
    swords.ability("pickaxe", AbilitySlot.THIRD, 1);
    swords.bench.handler("swords", "pickaxe", AbilitySlot.THIRD, WhettedPick.class);
    swords.ritual(1);
    swords.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));

    PlayerInteractEvent e = swords.grind();

    assertThat(e.isCancelled()).isTrue();
    assertThat(swords.bench.player.level()).isEqualTo(8);
    assertThat(swords.bench.player.inventory().mainHand().damage()).isEqualTo(15);
  }

  @Test
  void theSharedRitualTimerBlocksASecondHone() {
    swords.ability("pickaxe", AbilitySlot.THIRD, 3);
    swords.ritual(1);
    swords.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));

    swords.grind();
    swords.grind();

    assertThat(swords.bench.player.level()).isEqualTo(8);
  }

  @Test
  void aPlayerWithoutItCannotHoneAPickaxe() {
    swords.bench.kit.mutate("swords", "pickaxe");
    swords.ritual(1);
    swords.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));

    swords.grind();

    assertThat(swords.bench.player.level()).isEqualTo(10);
  }
}
