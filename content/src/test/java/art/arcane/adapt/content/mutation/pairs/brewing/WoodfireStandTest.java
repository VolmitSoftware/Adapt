package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Axes, second ability: Woodfire Stand heats stands with campfires and fed logs. */
class WoodfireStandTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAxes.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private FakeLiving armored(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    return zombie;
  }

  @Test
  void aFedLogSpeedsTheBrewingStand() {
    bench.ability("brewing", "axes", AbilitySlot.SECOND, 3);
    WoodfireStand ability = bench.handler("brewing", "axes", AbilitySlot.SECOND, WoodfireStand.class);
    BlockRef stand = stand("stone");
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBrewingTime(400);

    feed(stand, 2);
    ability.onTick();
    bench.advance(1);

    assertThat(inside.brewingTime()).isEqualTo(397);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void aLitCampfireUnderTheStandHeatsIt() {
    bench.ability("brewing", "axes", AbilitySlot.SECOND, 1);
    WoodfireStand ability = bench.handler("brewing", "axes", AbilitySlot.SECOND, WoodfireStand.class);
    BlockRef stand = stand("campfire");
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBrewingTime(400);
    feed(stand, 1);
    inside.setBrewingTime(400);

    ability.onTick();
    bench.advance(1);

    assertThat(inside.brewingTime()).isLessThan(399);
  }

  @Test
  void anIdleStandTakesNoLog() {
    bench.ability("brewing", "axes", AbilitySlot.SECOND, 3);
    BlockRef stand = stand("stone");

    feed(stand, 1);

    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(3);
  }

  private BlockRef stand(String below) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 3), FakeBlockState.of(below));
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    return stand;
  }

  private void feed(BlockRef stand, int times) {
    ItemRef logs = new FakeItem(Id.minecraft("oak_log"), 3);
    bench.player.holding(logs);
    for (int i = 0; i < times; i++) {
      bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
          bench.player.inventory().mainHand(), stand, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    }
  }
}
