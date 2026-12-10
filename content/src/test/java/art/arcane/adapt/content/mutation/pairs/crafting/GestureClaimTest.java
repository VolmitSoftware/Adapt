package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.crafting.CraftingCompactor;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.item.AdaptItems;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Items that claim gestures: with the Artificer's Crook or the chalk wand in the main hand, Sneak + Swap Hands at a
 * crafting table is theirs, so Charnel Compactor presses nothing. The claim holds off mutation abilities only, and the
 * Compactor that Unmaker lends its level still answers the gesture, so these tests read the bones and not the swap.
 */
class GestureClaimTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillTragOul.class, "tragoul", List.of(SkillGolemancy.class, SkillArchitect.class));
    craft.bench.world.set(new BlockPos(0, 62, 2), FakeBlockState.of("crafting_table"));
    craft.bench.player.setSneaking(true);
    craft.ability(AbilitySlot.THIRD, 1, CharnelCompactor.class);
    craft.learn("crafting", "crafting/compactor", 1, CraftingCompactor.class);
    craft.bench.player.inventory().setItem(20, CraftingBench.item("bone", 6));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theCrookInTheMainHandPressesNoBones() {
    craft.bench.player.holding(GolemItems.crook());

    swap();

    assertThat(craft.bench.count(Id.minecraft("bone"))).isEqualTo(6);
    assertThat(craft.bench.count(Id.minecraft("bone_block"))).isZero();
  }

  @Test
  void theChalkWandInTheMainHandPressesNoBones() {
    craft.bench.player.holding(ChalkWandItem.create(ChalkWandItem.Mode.LINE));

    swap();

    assertThat(craft.bench.count(Id.minecraft("bone"))).isEqualTo(6);
    assertThat(craft.bench.count(Id.minecraft("bone_block"))).isZero();
  }

  @Test
  void bareHandedTheBonesArePressed() {
    swap();

    assertThat(craft.bench.count(Id.minecraft("bone"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("bone_block"))).isEqualTo(2);
  }

  @Test
  void aGolemItemThatIsNotTheCrookLeavesTheGestureToTheAbility() {
    craft.bench.player.holding(GolemItems.blankCore());

    swap();

    assertThat(craft.bench.count(Id.minecraft("bone_block"))).isEqualTo(2);
  }

  @Test
  void theCrookInTheOffHandClaimsNothing() {
    craft.bench.player.inventory().setOffHand(GolemItems.crook());

    swap();

    assertThat(craft.bench.count(Id.minecraft("bone_block"))).isEqualTo(2);
  }

  @Test
  void onlyTheCrookAmongGolemItemsClaimsGestures() {
    assertThat(AdaptItems.of(GolemItems.crook())).isSameAs(GolemItems.ITEM);
    assertThat(GolemItems.ITEM.claimsGestures(GolemItems.crook())).isTrue();
    for (ItemRef other : List.of(GolemItems.blankCore(), GolemItems.core(GolemCoreType.GUARDIAN), GolemItems.blankNode(),
        GolemItems.node(NodeType.GUARD), GolemItems.blankRune(), GolemItems.masterworkHeart())) {
      assertThat(AdaptItems.of(other)).isSameAs(GolemItems.ITEM);
      assertThat(GolemItems.ITEM.claimsGestures(other)).as(other.displayName()).isFalse();
    }
  }

  @Test
  void everyChalkWandModeAndTheTapeClaimGestures() {
    List<ItemRef> chalk = new ArrayList<>();
    for (ChalkWandItem.Mode mode : ChalkWandItem.Mode.values()) {
      chalk.add(ChalkWandItem.create(mode));
    }
    chalk.add(ChalkWandItem.createTape());

    for (ItemRef item : chalk) {
      assertThat(AdaptItems.of(item)).isSameAs(ArchitectChalkLine.ITEM);
      assertThat(ArchitectChalkLine.ITEM.claimsGestures(item)).as(item.displayName()).isTrue();
    }
  }

  private PlayerSwapHandItemsEvent swap() {
    ItemRef main = craft.bench.player.inventory().mainHand();
    ItemRef off = craft.bench.player.inventory().offHand();
    return craft.bench.adapt.post(new PlayerSwapHandItemsEvent(craft.bench.player,
        off == null ? FakeItem.empty() : off, main == null ? FakeItem.empty() : main));
  }
}
