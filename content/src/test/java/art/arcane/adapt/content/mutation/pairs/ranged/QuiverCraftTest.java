package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Crafting, first ability: Quiver Craft fletches arrows when a draw finds none. */
class QuiverCraftTest {
  private static final Id FLINT = Id.minecraft("flint");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id FEATHER = Id.minecraft("feather");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillCrafting.class));
    new Archery(bench);
    bench.player.inventory().addItem(new FakeItem(FLINT, 3));
    bench.player.inventory().addItem(new FakeItem(STICK, 3));
    bench.player.inventory().addItem(new FakeItem(FEATHER, 3));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anEmptyDrawCraftsFourArrowsFromOneSetAtTheFirstLevel() {
    bench.ability("ranged", "crafting", AbilitySlot.FIRST, 1);

    draw();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(4);
    assertThat(bench.count(FLINT)).isEqualTo(2);
    assertThat(bench.count(FEATHER)).isEqualTo(2);
  }

  @Test
  void theTopLevelCraftsTwelveFromThreeSets() {
    bench.ability("ranged", "crafting", AbilitySlot.FIRST, 3);

    draw();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(12);
    assertThat(bench.count(STICK)).isZero();
  }

  @Test
  void anOffhandFeatherCannotPayForASecondSetFromStorage() {
    bench.ability("ranged", "crafting", AbilitySlot.FIRST, 3);
    bench.player.inventory().removeItem(FEATHER, 2);
    bench.player.inventory().setOffHand(FakeItem.of("feather"));

    draw();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(4);
    assertThat(bench.count(FLINT)).isEqualTo(2);
    assertThat(bench.count(STICK)).isEqualTo(2);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void aDrawWithArrowsLeftCraftsNothing() {
    bench.ability("ranged", "crafting", AbilitySlot.FIRST, 3);
    bench.player.inventory().addItem(new FakeItem(ArrowShots.ARROW, 1));

    draw();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);
    assertThat(bench.count(FLINT)).isEqualTo(3);
  }

  @Test
  void anEmptyDrawOnABlockWhoseUseIsDeniedStillCrafts() {
    bench.ability("ranged", "crafting", AbilitySlot.FIRST, 1);

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(4);
  }

  @Test
  void aDrawWhoseItemUseIsDeniedCraftsNothing() {
    bench.ability("ranged", "crafting", AbilitySlot.FIRST, 1);

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(bench.count(ArrowShots.ARROW)).isZero();
  }

  private void draw() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
