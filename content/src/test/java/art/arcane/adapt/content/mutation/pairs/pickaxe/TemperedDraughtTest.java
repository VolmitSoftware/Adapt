package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Brewing, second ability: Tempered Draught repairs the pickaxe when you drink. */
class TemperedDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBrewing.class));
    bench.kit.mutate("pickaxe", "brewing");
    PickaxeKit.learn(bench, "pickaxe", EternalPick.class, 1);
    pickaxe = FakeItem.tool("iron_pickaxe", 250).withDamage(100);
    bench.player.inventory().setOffHand(pickaxe);
    bench.player.holding(FakeItem.of("potion"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void drinkingRestoresThePickaxeOnceAMinute() {
    bench.kit.learn("pickaxe", "brewing", AbilitySlot.SECOND, 1);

    drink();
    drink();

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(80);
  }

  @Test
  void theTopLevelRestoresFifty() {
    bench.kit.learn("pickaxe", "brewing", AbilitySlot.SECOND, 3);

    drink();

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(50);
  }

  @Test
  void withoutTheAbilityTheDrinkRepairsNothing() {

    drink();

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(100);
  }

  private void drink() {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, bench.player.inventory().mainHand(), Hand.MAIN_HAND, null));
  }
}
