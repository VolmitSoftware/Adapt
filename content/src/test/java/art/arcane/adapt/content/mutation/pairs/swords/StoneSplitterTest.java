package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Pickaxe, first ability: Stone Splitter breaks a hole with the hotbar pickaxe. */
class StoneSplitterTest {
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private LungeBench swords;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillPickaxes.class));
    for (int z = 1; z <= 3; z++) {
      swords.bench.world.set(0, 61, z, "stone");
      swords.bench.world.set(0, 62, z, "stone");
    }
    swords.bench.player.setSprinting(true);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSprintingSwingBreaksAOneByTwoHoleWithTheHotbarPickaxe() {
    swords.bench.ability("swords", "pickaxe", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "pickaxe", AbilitySlot.FIRST, StoneSplitter.class)).isNotNull();
    swords.bench.player.inventory().setItem(3, FakeItem.tool("iron_pickaxe", 250));

    swing();

    assertThat(type(1, 61)).isNotEqualTo(STONE);
    assertThat(type(1, 62)).isNotEqualTo(STONE);
    assertThat(type(2, 61)).isEqualTo(STONE);
    ItemRef pickaxe = swords.bench.player.inventory().item(3);
    assertThat(pickaxe.damage()).isEqualTo(2);
  }

  @Test
  void theTopLevelGoesThreeDeep() {
    swords.bench.ability("swords", "pickaxe", AbilitySlot.FIRST, 3);
    swords.bench.player.inventory().setItem(3, FakeItem.tool("iron_pickaxe", 250));

    swing();

    assertThat(type(3, 61)).isNotEqualTo(STONE);
    assertThat(type(3, 62)).isNotEqualTo(STONE);
  }

  @Test
  void withoutAPickaxeOnTheHotbarTheStoneStays() {
    swords.bench.ability("swords", "pickaxe", AbilitySlot.FIRST, 3);

    swing();

    assertThat(type(1, 61)).isEqualTo(STONE);
  }

  @Test
  void aWalkingSwingDoesNotSplit() {
    swords.bench.ability("swords", "pickaxe", AbilitySlot.FIRST, 3);
    swords.bench.player.inventory().setItem(3, FakeItem.tool("iron_pickaxe", 250));
    swords.bench.player.setSprinting(false);

    swing();

    assertThat(type(1, 61)).isEqualTo(STONE);
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), swords.bench.world.blockAt(0, 61, 1), BlockFace.NORTH, null, null,
        null));
  }

  private Id type(int z, int y) {
    return swords.bench.world.blockAt(0, y, z).type();
  }
}
