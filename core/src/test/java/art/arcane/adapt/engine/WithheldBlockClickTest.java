package art.arcane.adapt.engine;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AnnotatedHandlers;
import art.arcane.adapt.platform.event.EventListener;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.HandlerMethod;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** Paper posts a right click at a creature as a click on the block behind it, with only the block use denied. */
class WithheldBlockClickTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private BlockRef wall;
  private final List<PlayerInteractEvent> seen = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of());
    player = platform.player("Clicker", 0.5D, 61D, 0.5D);
    wall = platform.world().set(0, 62, 3, "stone").blockAt(0, 62, 3);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void nestedClickCannotReplaceTheOuterArrivalVerdict() throws Exception {
    PlayerInteractEvent outer = click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT);
    plain(event -> { }).handle(outer);
    plain(event -> { }).handle(click(Hand.MAIN_HAND, UseResult.DEFAULT, UseResult.DEFAULT));
    plain(seen::add).handle(outer);
    assertThat(seen).hasSize(1);
    assertThat(seen.getFirst().blockWithheld()).isTrue();
  }

  @Test
  void aClickAtACreatureInFrontOfABlockArrivesAsAClickOnAir() throws Exception {
    PlayerInteractEvent click = click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT);

    plain(seen::add).handle(click);

    assertThat(seen).hasSize(1);
    PlayerInteractEvent air = seen.getFirst();
    assertThat(air.action()).isEqualTo(InteractAction.RIGHT_CLICK_AIR);
    assertThat(air.clickedBlock()).isNull();
    assertThat(air.clickedFace()).isNull();
    assertThat(air.clickedPosition()).isNull();
    assertThat(air.player()).isSameAs(player);
    assertThat(air.hand()).isEqualTo(Hand.MAIN_HAND);
    assertThat(air.useBlock()).isEqualTo(UseResult.DENY);
    assertThat(air.useItem()).isEqualTo(UseResult.DEFAULT);
    assertThat(air.dispatchId()).isEqualTo(click.dispatchId());
  }

  @Test
  void theBlockBehindTheCreatureIsNotAimedAt() throws Exception {
    PlayerInteractEvent onAir = new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null,
        UseResult.DENY, UseResult.DEFAULT);
    PlayerInteractEvent onBlock = click(Hand.MAIN_HAND, UseResult.DEFAULT, UseResult.DEFAULT);

    plain(seen::add).handle(click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT));

    assertThat(BlockClicks.aimed(onAir, 5)).isEqualTo(wall);
    assertThat(BlockClicks.aimed(onBlock, 5)).isEqualTo(wall);
    assertThat(BlockClicks.aimed(seen.getFirst(), 5)).isNull();
  }

  @Test
  void anItemUseTheHandlerRefusedIsRefusedOnThePostedClick() throws Exception {
    PlayerInteractEvent click = click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT);

    plain((PlayerInteractEvent e) -> e.setCancelled(true)).handle(click);
    plain(seen::add).handle(click);

    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
    assertThat(seen).isEmpty();
  }

  @Test
  void aHandlerThatUncancelsTheClickDoesNotOpenTheBlock() throws Exception {
    PlayerInteractEvent click = click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT);

    plain((PlayerInteractEvent e) -> e.setCancelled(false)).handle(click);

    assertThat(click.useBlock()).isEqualTo(UseResult.DENY);
  }

  @Test
  void aFullyDeniedClickIsSkipped() throws Exception {
    plain(seen::add).handle(click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DENY));

    assertThat(seen).isEmpty();
  }

  @Test
  void aBlockClickAnEarlierHandlerTookIsNotHandedOnAsAClickOnAir() throws Exception {
    PlayerInteractEvent click = click(Hand.MAIN_HAND, UseResult.DEFAULT, UseResult.DEFAULT);

    plain((PlayerInteractEvent e) -> e.setUseBlock(UseResult.DENY)).handle(click);
    plain(seen::add).handle(click);

    assertThat(seen).isEmpty();
  }

  @Test
  void theItemUseThatFollowsABlockClickIsNotASecondClick() throws Exception {
    EventListener<AdaptEvent> handler = plain(seen::add);

    handler.handle(click(Hand.MAIN_HAND, UseResult.DEFAULT, UseResult.DEFAULT));
    handler.handle(click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT));
    platform.scheduler().advance(1);
    handler.handle(click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT));
    assertThat(seen).hasSize(1);

    platform.scheduler().advance(1);
    handler.handle(click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT));
    assertThat(seen).hasSize(2);
  }

  @Test
  void aHeldButtonAndTheOtherHandEachClickOnTheirOwn() throws Exception {
    EventListener<AdaptEvent> handler = plain(seen::add);

    for (int repeat = 0; repeat < 3; repeat++) {
      handler.handle(click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT));
      handler.handle(click(Hand.OFF_HAND, UseResult.DENY, UseResult.DEFAULT));
      platform.scheduler().advance(4);
    }

    assertThat(seen).hasSize(6);
  }

  @Test
  void aHandlerThatReceivesCancelledEventsGetsThePostedClick() throws Exception {
    PlayerInteractEvent click = click(Hand.MAIN_HAND, UseResult.DENY, UseResult.DEFAULT);

    gate("receiving", seen::add).handle(click);

    assertThat(seen).containsExactly(click);
    assertThat(seen.getFirst().clickedBlock()).isEqualTo(wall);
  }

  private PlayerInteractEvent click(Hand hand, UseResult useBlock, UseResult useItem) {
    return new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, hand, null, wall, BlockFace.NORTH, null, useBlock, useItem);
  }

  private static EventListener<AdaptEvent> plain(Consumer<PlayerInteractEvent> handler) {
    return gate("plain", handler);
  }

  private static EventListener<AdaptEvent> gate(String name, Consumer<PlayerInteractEvent> handler) {
    HandlerMethod method = AnnotatedHandlers.of(Handlers.class).stream()
        .filter((HandlerMethod candidate) -> candidate.method().getName().equals(name)).findFirst().orElseThrow();
    return ComponentRegistrar.gate(new Object(), method, (AdaptEvent event) -> handler.accept((PlayerInteractEvent) event));
  }

  static final class Handlers {
    @Handle
    public void plain(PlayerInteractEvent event) {
    }

    @ReceiveCancelledEvents
    @Handle
    public void receiving(PlayerInteractEvent event) {
    }
  }
}
