package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Discovery, third ability: Seeking Tome points a compass at a treasure book's structure. */
class SeekingTomeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aMendingBookPointsTheCompassAtTheStrongholdOnce() {
    bench.ability("enchanting", "discovery", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "discovery", AbilitySlot.THIRD, SeekingTome.class)).isNotNull();
    Loc stronghold = new Loc(bench.world, 400D, 30D, 0D, 0F, 0F);
    bench.world.nearestStructure(Id.minecraft("stronghold"), stronghold);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.of("compass"), Moves.book("mending", 1));
    assertThat(click.cursor().isEmpty()).isTrue();
    bench.player.holding(click.currentItem());
    use();
    assertThat(bench.player.compassTarget()).isEqualTo(stronghold);
    bench.player.setCompassTarget(null);
    use();

    assertThat(bench.player.compassTarget()).isNull();
  }

  @Test
  void theTopLevelChargesThreePulses() {
    bench.ability("enchanting", "discovery", AbilitySlot.THIRD, 3);
    Loc stronghold = new Loc(bench.world, 400D, 30D, 0D, 0F, 0F);
    bench.world.nearestStructure(Id.minecraft("stronghold"), stronghold);
    bench.player.holding(Moves.bookClick(bench, FakeItem.of("compass"), Moves.book("mending", 1)).currentItem());

    use();
    use();
    bench.player.setCompassTarget(null);
    use();
    assertThat(bench.player.compassTarget()).isEqualTo(stronghold);
    bench.player.setCompassTarget(null);
    use();

    assertThat(bench.player.compassTarget()).isNull();
  }

  @Test
  void anOrdinaryBookStaysOnTheCursor() {
    bench.ability("enchanting", "discovery", AbilitySlot.THIRD, 3);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.of("compass"), Moves.book("sharpness", 3));

    assertThat(click.cursor().isEmpty()).isFalse();
  }

  @Test
  void aStackOfCompassesIsRefusedWithAReasonAndKeepsTheBook() {
    bench.ability("enchanting", "discovery", AbilitySlot.THIRD, 1);
    FakeItem compasses = FakeItem.of("compass");
    compasses.setAmount(2);

    InventoryClickEvent click = Moves.bookClick(bench, compasses, Moves.book("mending", 1));

    assertThat(click.isCancelled()).isTrue();
    assertThat(click.cursor().isEmpty()).isFalse();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("One compass at a time"));
  }

  @Test
  void aChargedCompassWithNoStructureInReachSaysSoAndKeepsItsCharge() {
    bench.ability("enchanting", "discovery", AbilitySlot.THIRD, 1);
    ItemRef charged = Moves.bookClick(bench, FakeItem.of("compass"), Moves.book("mending", 1)).currentItem();
    bench.player.holding(charged);

    use();

    assertThat(bench.player.compassTarget()).isNull();
    assertThat(bench.player.inventory().mainHand().isSimilar(charged)).isTrue();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("No stronghold nearby"));
  }

  private void use() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
