package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A Whetstone Ritual it cannot pay for says what is missing on the action bar. */
class SwordsWhetstoneRitualRefusalTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class));
    bench.platform.items().durability("iron_sword", 250);
    SwordsWhetstoneRitual ritual = (SwordsWhetstoneRitual) bench.registry.getAdaptation(SwordsWhetstoneRitual.ID);
    bench.profile.getData().getSkillLine("swords").setAdaptation(ritual, 1);
    bench.world.set(0, 61, 2, "grindstone");
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void tooFewLevelsSaysHowManyItNeeds() {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.setLevel(1);

    grind();

    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs 2 levels"));
  }

  @Test
  void aWornSwordSaysHowMuchDurabilityItNeeds() {
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    sword.setDamage(245);
    bench.player.holding(sword);
    bench.player.setLevel(10);

    grind();

    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs 16 sword durability"));
    assertThat(bench.player.level()).isEqualTo(10);
  }

  @Test
  void aSecondRitualOnCooldownSaysWhenItIsReady() {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.setLevel(10);

    grind();
    grind();

    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Ready in"));
  }

  private void grind() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), bench.world.blockAt(0, 61, 2), null, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
