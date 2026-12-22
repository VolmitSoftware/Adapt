package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MemoryData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class TemporaryGolemTest {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final DataKey<String> MARKER = DataKey.of(Id.of("adapt", "temporary_golem"), DataCodecs.STRING);

  private final WorldRef world = mock(WorldRef.class);
  private final AdaptScheduler scheduler = mock(AdaptScheduler.class);
  private final PlayerRef owner = mock(PlayerRef.class);
  private final UUID ownerId = UUID.randomUUID();
  private final List<MobRef> spawned = new ArrayList<>();
  private final List<boolean[]> removed = new ArrayList<>();
  private MockedStatic<AdaptApi> api;

  @BeforeEach
  void setUp() {
    lenient().when(owner.uuid()).thenReturn(ownerId);
    lenient().when(world.spawn(eq(IRON_GOLEM), any(Loc.class), any())).thenAnswer(invocation -> {
      MobRef golem = golem();
      invocation.<Consumer<EntityRef>>getArgument(2).accept(golem);
      spawned.add(golem);
      return golem;
    });
    lenient().when(scheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any())).thenAnswer(invocation -> {
      if (invocation.<Long>getArgument(2) == 0L) {
        invocation.<Runnable>getArgument(1).run();
      }
      return true;
    });
    api = mockStatic(AdaptApi.class);
    api.when(AdaptApi::scheduler).thenReturn(scheduler);
  }

  @AfterEach
  void tearDown() {
    TemporaryGolem.clear();
    api.close();
  }

  @Test
  void spawnRaisesAMarkedUnsavedGolemWithTheAskedStats() {
    MobRef golem = TemporaryGolem.spawn(owner, at(), 40D, 7D, 30_000L, GolemCoreType.GUARDIAN);

    assertThat(golem).isNotNull();
    assertThat(TemporaryGolem.is(golem)).isTrue();
    assertThat(TemporaryGolem.owner(golem)).isEqualTo(ownerId);
    assertThat(golem.data().get(MARKER)).isEqualTo(ownerId.toString());
    verify(golem).setPersistent(false);
    verify(golem).setCanPickupItems(false);
    verify(golem).setAttributeBase(Attributes.MAX_HEALTH, 40D);
    verify(golem).setAttributeBase(Attributes.ATTACK_DAMAGE, 7D);
    verify(golem).setHealth(40D);
    verify(golem.goals()).add(anyInt(), any(AdaptGoal.class));
  }

  @Test
  void spawnRefusesNoHealthOrNoLifetime() {
    assertThat(TemporaryGolem.spawn(owner, at(), 0D, 7D, 30_000L, GolemCoreType.GUARDIAN)).isNull();
    assertThat(TemporaryGolem.spawn(owner, at(), 40D, 7D, 0L, GolemCoreType.GUARDIAN)).isNull();
    assertThat(spawned).isEmpty();
  }

  @Test
  void aDeathDropsNothingAndGivesNoXp() {
    MobRef golem = TemporaryGolem.spawn(owner, at(), 40D, 7D, 30_000L, GolemCoreType.GATHERER);
    verify(golem.goals(), never()).add(anyInt(), any(AdaptGoal.class));
    EntityDeathEvent death = new EntityDeathEvent(golem, null, null, null, DamageCause.ENTITY_ATTACK,
        List.<ItemRef>of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 5);

    TemporaryGolem.settleDeath(death);

    assertThat(death.drops()).isEmpty();
    assertThat(death.droppedExp()).isZero();
    assertThat(TemporaryGolem.owner(golem)).isNull();
  }

  @Test
  void clearRemovesEveryLiveGolemAndALeftoverIsSweptOnLoad() {
    TemporaryGolem.spawn(owner, at(), 40D, 7D, 30_000L, GolemCoreType.GUARDIAN);

    TemporaryGolem.clear();

    assertThat(removed.getFirst()[0]).isTrue();
    MobRef leftover = golem();
    leftover.data().set(MARKER, ownerId.toString());
    assertThat(TemporaryGolem.sweepLeftover(leftover)).isTrue();
    assertThat(removed.getLast()[0]).isTrue();
    assertThat(TemporaryGolem.sweepLeftover(golem())).isFalse();
  }

  private Loc at() {
    return new Loc(world, 0.5D, 64D, 0.5D);
  }

  private MobRef golem() {
    MobRef golem = mock(MobRef.class);
    MemoryData data = new MemoryData();
    UUID id = UUID.randomUUID();
    boolean[] gone = {false};
    removed.add(gone);
    MobGoalsRef goals = mock(MobGoalsRef.class);
    lenient().when(golem.data()).thenReturn(data);
    lenient().when(golem.uuid()).thenReturn(id);
    lenient().when(golem.type()).thenReturn(IRON_GOLEM);
    lenient().when(golem.goals()).thenReturn(goals);
    lenient().when(golem.isValid()).thenAnswer(invocation -> !gone[0]);
    lenient().doAnswer(invocation -> {
      gone[0] = true;
      return null;
    }).when(golem).remove();
    return golem;
  }
}
