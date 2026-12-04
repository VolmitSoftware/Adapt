package art.arcane.adapt.content.adaptation.sword.blocks;

import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords Fuel pays from a sword on the hotbar, so a tool-hand Architect upgrade can spend it. */
class SwordsFuelTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private FuelBlock<?> fuel;
  private FuelUse use;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Builder", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.of("stone"));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    adapt.join(player);
    fuel = SkillHost.of(adapt.core().getAdaptServer().getSkillRegistry().getSkill(SkillSwords.ID)).getFuel();
    use = new FuelUse(player, fuel);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSwordOnTheHotbarPaysWhileABlockIsHeld() {
    player.inventory().setItem(6, FakeItem.tool("iron_sword", 250));

    assertThat(fuel.canPay(use)).isTrue();
    assertThat(fuel.pay(use)).isTrue();
    assertThat(player.inventory().item(6).damage()).isEqualTo(5);
  }

  @Test
  void aWornOutOrBackpackSwordCannotPay() {
    FakeItem worn = FakeItem.tool("iron_sword", 250);
    worn.setDamage(246);
    player.inventory().setItem(2, worn);
    player.inventory().setItem(20, FakeItem.tool("iron_sword", 250));

    assertThat(fuel.canPay(use)).isFalse();
  }
}
