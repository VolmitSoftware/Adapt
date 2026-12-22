package art.arcane.adapt.content.golem;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemSummonedTest extends AdaptTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000b9");
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000c9");

  private FakeGolemPlatform platform;
  private GolemRegistry registry;
  private WorldRef world;
  private PlayerRef owner;
  private Loc ownerAt;

  @BeforeEach
  void setUp() {
    platform = new FakeGolemPlatform();
    registry = new GolemRegistry(platform, GolemSettings::defaults, new RecordingGolemLifecycle());
    world = mock(WorldRef.class);
    lenient().when(world.uid()).thenReturn(WORLD);
    lenient().when(world.entitiesIn(any(Box.class), nullable(Predicate.class))).thenReturn(List.of());
    ownerAt = new Loc(world, 0.5D, 64D, 0.5D);
    owner = mock(PlayerRef.class);
    lenient().when(owner.uuid()).thenReturn(OWNER);
    lenient().when(owner.name()).thenReturn("Steve");
    lenient().when(owner.isOnline()).thenReturn(true);
    lenient().when(owner.location()).thenAnswer(invocation -> ownerAt);
    platform.join(OWNER, new GolemRoster());
    platform.players.put(OWNER, owner);
  }

  @Test
  void aSummonedGolemTakesNoRosterSlotAndIsFlaggedForTheRefusals() {
    MobRef body = golem();

    GolemHandle handle = registry.bindSummoned(owner, body, 200);

    assertThat(handle.summoned()).isTrue();
    assertThat(registry.handle(body)).contains(handle);
    assertThat(platform.rosters.get(OWNER).golemCount()).isZero();
  }

  @Test
  void aSecondSummonDismissesTheFirst() {
    MobRef first = golem();
    GolemHandle firstHandle = registry.bindSummoned(owner, first, 200);

    GolemHandle second = registry.bindSummoned(owner, golem(), 200);

    assertThat(firstHandle.isRetired()).isTrue();
    verify(first).remove();
    assertThat(registry.loadedOf(OWNER)).containsExactly(second);
  }

  @Test
  void itIsRemovedWhenTheOwnerWalksPastThirtyTwoBlocks() {
    MobRef body = golem();
    GolemHandle handle = registry.bindSummoned(owner, body, 2_000);
    ownerAt = new Loc(world, 80.5D, 64D, 0.5D);

    platform.runDelayed();

    assertThat(handle.isRetired()).isTrue();
    verify(body).remove();
  }

  @Test
  void itIsRemovedWhenItsTimeRunsOutAndStaysWhileThereIsTimeLeft() {
    MobRef body = golem();
    GolemHandle handle = registry.bindSummoned(owner, body, 60);

    platform.runDelayed();
    assertThat(handle.isRetired()).isFalse();
    platform.runDelayed();
    platform.runDelayed();

    assertThat(handle.isRetired()).isTrue();
  }

  @Test
  void itIsRemovedWhenTheOwnerLogsOut() {
    MobRef body = golem();
    GolemHandle handle = registry.bindSummoned(owner, body, 2_000);
    when(owner.isOnline()).thenReturn(false);

    platform.runDelayed();

    assertThat(handle.isRetired()).isTrue();
  }

  @Test
  void itDropsNoLootAndGivesNoExperienceWhenItDies() {
    MobRef body = golem();
    registry.bindSummoned(owner, body, 200);
    List<ItemRef> drops = new ArrayList<>(List.of(mock(ItemRef.class)));
    EntityDeathEvent death = mock(EntityDeathEvent.class);
    when(death.entity()).thenReturn(body);
    when(death.drops()).thenReturn(drops);

    registry.on(death);

    assertThat(drops).isEmpty();
    verify(death).setDroppedExp(0);
    assertThat(registry.handle(body)).isEmpty();
  }

  @Test
  void onlyAnUnboundIronGolemWithALifetimeCanBeSummoned() {
    MobRef copper = GolemTestEntities.golem(GolemBody.COPPER);
    when(copper.location()).thenReturn(ownerAt);

    assertThatThrownBy(() -> registry.bindSummoned(owner, copper, 200)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> registry.bindSummoned(owner, golem(), 0)).isInstanceOf(IllegalStateException.class);
  }

  private MobRef golem() {
    MobRef golem = GolemTestEntities.golem(GolemBody.IRON);
    lenient().when(golem.location()).thenAnswer(invocation -> new Loc(world, 1.5D, 64D, 0.5D));
    lenient().when(golem.world()).thenReturn(world);
    lenient().when(golem.isValid()).thenReturn(true);
    return golem;
  }
}
