package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Architect, third ability: Swift Lift stretches and softens Elevator links. */
class SwiftLiftTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final DataKey<Integer> ELEVATOR = DataKey.adapt("elevator", DataCodecs.INT);
  private static final DataKey<Integer> TARGET_UP = DataKey.adapt("target_up", DataCodecs.INT);

  @Test
  void anEfficiencyBookLinksAnElevatorTwentyBlocksUpAtTheTopLevel() {
    bench.ability("enchanting", "architect", AbilitySlot.THIRD, 3);
    assertThat(bench.handler("enchanting", "architect", AbilitySlot.THIRD, SwiftLift.class)).isNotNull();
    BlockRef lower = elevator(SignatureBench.Y);
    elevator(SignatureBench.Y + 20);

    use(lower, Moves.book("efficiency", 1));

    assertThat(lower.data().getOrDefault(TARGET_UP, 0)).isEqualTo(20);
    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void theFirstLevelReachesOnlyFourBlocksFurther() {
    bench.ability("enchanting", "architect", AbilitySlot.THIRD, 1);
    BlockRef lower = elevator(SignatureBench.Y);
    elevator(SignatureBench.Y + 20);

    use(lower, Moves.book("efficiency", 1));

    assertThat(lower.data().getOrDefault(TARGET_UP, 0)).isZero();
    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  @Test
  void aFeatherFallingBookSoftensTheTripDown() {
    bench.ability("enchanting", "architect", AbilitySlot.THIRD, 1);
    BlockRef upper = elevator(SignatureBench.Y + 10);
    use(upper, Moves.book("feather_falling", 1));

    bench.adapt.post(new PlayerTeleportEvent(bench.player, new Loc(bench.world, 3.5D, SignatureBench.Y + 11, 0.5D, 0F, 0F),
        new Loc(bench.world, 3.5D, SignatureBench.Y + 1, 0.5D, 0F, 0F), TeleportCause.PLUGIN));

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "fall", 6D).isCancelled()).isTrue();
  }

  @Test
  void aNewElevatorWhereASoftenedOneWasBrokenTakesAnotherFeatherFallingBook() {
    bench.ability("enchanting", "architect", AbilitySlot.THIRD, 1);
    BlockRef first = elevator(SignatureBench.Y + 10);
    use(first, Moves.book("feather_falling", 1));
    bench.adapt.post(new BlockBreakEvent(bench.player, first, true, 0));
    first.data().remove(ELEVATOR);
    bench.world.set(3, SignatureBench.Y + 10, 0, "air");

    BlockRef second = elevator(SignatureBench.Y + 10);
    use(second, Moves.book("feather_falling", 1));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  private BlockRef elevator(int y) {
    bench.world.set(3, y, 0, "white_wool");
    BlockRef block = bench.world.blockAt(3, y, 0);
    block.data().set(ELEVATOR, 10);
    return block;
  }

  private void use(BlockRef block, ItemRef book) {
    bench.player.holding(book);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, book, block,
        BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
