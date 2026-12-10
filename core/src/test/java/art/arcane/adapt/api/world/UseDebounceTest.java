package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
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

/** Paper's event pairs for one click, a held button and fresh clicks, against a bind. */
class UseDebounceTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private FakeLiving pet;
  private FakeLiving stranger;
  private BlockRef floor;
  private BlockRef wall;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of());
    player = platform.player("Clicker", 0.5D, 61D, 0.5D);
    pet = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    stranger = platform.world().add(new FakeLiving(Id.minecraft("cow"), new Loc(platform.world(), 4.5D, 61D, 0.5D)));
    floor = platform.world().set(0, 60, 3, "stone").blockAt(0, 60, 3);
    wall = platform.world().set(3, 61, 0, "stone").blockAt(3, 61, 0);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void theItemUseAnEntityClickSendsOnItsTickOrTheNextIsRefused() {
    UseDebounce.bound(onEntity(pet, Hand.MAIN_HAND));

    assertThat(UseDebounce.mayUse(onAir(Hand.MAIN_HAND))).isFalse();
    platform.scheduler().advance(1);
    assertThat(UseDebounce.mayUse(onBlock(wall, UseResult.DENY))).isFalse();
  }

  @Test
  void aHeldButtonOnTheSameTargetIsRefusedWithItsEchoUntilReleased() {
    UseDebounce.bound(onEntity(pet, Hand.MAIN_HAND));
    for (int repeat = 0; repeat < 10; repeat++) {
      platform.scheduler().advance((int) UseDebounce.REPEAT_TICKS);
      assertThat(UseDebounce.mayUse(onEntity(pet, Hand.MAIN_HAND))).isFalse();
      assertThat(UseDebounce.mayUse(onAir(Hand.MAIN_HAND))).isFalse();
    }

    platform.scheduler().advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);

    assertThat(UseDebounce.mayUse(onEntity(pet, Hand.MAIN_HAND))).isTrue();
  }

  @Test
  void aClickOnAnotherTargetIsNeverRefused() {
    UseDebounce.bound(onBlock(floor, UseResult.DEFAULT));
    platform.scheduler().advance(2);

    assertThat(UseDebounce.mayUse(onBlock(wall, UseResult.DEFAULT))).isTrue();
    assertThat(UseDebounce.mayUse(onEntity(stranger, Hand.MAIN_HAND))).isTrue();
    assertThat(UseDebounce.mayUse(onAir(Hand.MAIN_HAND))).isTrue();
  }

  @Test
  void aDoubleClickFourTicksApartUsesTwiceAfterABindOnAnotherTarget() {
    UseDebounce.bound(onEntity(pet, Hand.MAIN_HAND));
    UseDebounce.mayUse(onAir(Hand.MAIN_HAND));

    platform.scheduler().advance(4);
    boolean first = UseDebounce.mayUse(onBlock(wall, UseResult.DEFAULT));
    platform.scheduler().advance(4);
    boolean second = UseDebounce.mayUse(onBlock(wall, UseResult.DEFAULT));

    assertThat(first).isTrue();
    assertThat(second).isTrue();
  }

  @Test
  void aRefusedEchoDoesNotHoldOffTheNextClick() {
    UseDebounce.bound(onEntity(pet, Hand.MAIN_HAND));
    platform.scheduler().advance(1);
    assertThat(UseDebounce.mayUse(onAir(Hand.MAIN_HAND))).isFalse();

    platform.scheduler().advance(1);

    assertThat(UseDebounce.mayUse(onBlock(wall, UseResult.DEFAULT))).isTrue();
  }

  @Test
  void theOtherHandIsNeverRefused() {
    UseDebounce.bound(onEntity(pet, Hand.MAIN_HAND));

    assertThat(UseDebounce.mayUse(onEntity(pet, Hand.OFF_HAND))).isTrue();
  }

  @Test
  void anAttackRefusesOnlyItsOwnSwing() {
    UseDebounce.struck(player);
    assertThat(UseDebounce.mayUse(leftClickAir())).isFalse();

    platform.scheduler().advance(2);

    assertThat(UseDebounce.mayUse(leftClickAir())).isTrue();
    assertThat(UseDebounce.mayUse(onAir(Hand.MAIN_HAND))).isTrue();
  }

  private PlayerInteractEntityEvent onEntity(FakeLiving entity, Hand hand) {
    return new PlayerInteractEntityEvent(player, entity, hand, null);
  }

  private PlayerInteractEvent onAir(Hand hand) {
    return new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, hand, player.inventory().hand(hand), null, null,
        null, UseResult.DENY, UseResult.DEFAULT);
  }

  private PlayerInteractEvent onBlock(BlockRef block, UseResult blockUse) {
    return new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, player.inventory().mainHand(),
        block, BlockFace.UP, null, blockUse, UseResult.DEFAULT);
  }

  private PlayerInteractEvent leftClickAir() {
    return new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT);
  }
}
