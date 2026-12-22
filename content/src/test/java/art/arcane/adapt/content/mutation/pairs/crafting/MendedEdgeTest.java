package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Swords, third ability: Mended Edge repairs Masterwork swords on kills. */
class MendedEdgeTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillSwords.class, "swords");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void repairingAMasterworkAlsoTempersTheNextBlow() {
    craft.ability(AbilitySlot.THIRD, 3, MendedEdge.class);
    killWith(Forging.mark(FakeItem.tool("iron_sword", 250), 30));
    assertThat(craft.bench.player.effect(Id.minecraft("strength")).durationTicks()).isEqualTo(160);
  }

  @Test
  void aKillMendsOneAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, MendedEdge.class);

    assertThat(killWith(Forging.mark(FakeItem.tool("iron_sword", 250), 30))).isEqualTo(9);
  }

  @Test
  void theTopLevelMendsThree() {
    craft.ability(AbilitySlot.THIRD, 3, MendedEdge.class);

    assertThat(killWith(Forging.mark(FakeItem.tool("iron_sword", 250), 30))).isEqualTo(7);
  }

  @Test
  void aPlainSwordIsNotMended() {
    craft.ability(AbilitySlot.THIRD, 3, MendedEdge.class);

    assertThat(killWith(FakeItem.tool("iron_sword", 250))).isEqualTo(10);
  }

  @Test
  void aMendingKillRingsTheGrindstoneNotAChime() {
    craft.ability(AbilitySlot.THIRD, 1, MendedEdge.class);

    killWith(Forging.mark(FakeItem.tool("iron_sword", 250), 30));

    assertThat(craft.bench.player.heardSounds().contains(Id.minecraft("block.grindstone.use"))).isTrue();
    assertThat(craft.bench.player.heardSounds().contains(Id.minecraft("block.amethyst_block.chime"))).isFalse();
  }

  private int killWith(ItemRef sword) {
    sword.setDamage(10);
    craft.bench.player.holding(sword);
    craft.bench.adapt.post(new EntityDeathEvent(MutationKit.zombie(craft.bench.world, 2D, 61D, 2D), craft.bench.player,
        craft.bench.player, craft.bench.player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    return craft.bench.player.inventory().mainHand().damage();
  }
}
