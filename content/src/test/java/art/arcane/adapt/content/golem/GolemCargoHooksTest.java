package art.arcane.adapt.content.golem;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;

class GolemCargoHooksTest extends AdaptTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000c3a1");
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-00000000c3a2");
  private static final Id COBBLE = Id.minecraft("cobblestone");

  private GolemHandle handle;

  @BeforeEach
  void setUp() {
    MobRef body = GolemTestEntities.golem(GolemBody.BONE);
    lenient().when(body.isValid()).thenReturn(true);
    handle = new GolemHandle(body, GolemState.create(new GolemState.Seed(UUID.randomUUID(), OWNER, GolemBody.BONE, GolemCoreType.BLANK,
        GolemAnchor.of(WORLD, 0, 64, 0))), new FakeGolemPlatform());
  }

  @AfterEach
  void tearDown() {
    GolemCargo.clearSlotsOverride();
  }

  @Test
  void slotsOverrideRaisesTheCarryCapacityUntilCleared() {
    int base = GolemCapacity.carry(handle);
    GolemCargo.slotsOverride((GolemHandle golem) -> 9);

    assertThat(GolemCapacity.carry(handle)).isEqualTo(Math.max(base, 9 * 64));

    GolemCargo.clearSlotsOverride();
    assertThat(GolemCapacity.carry(handle)).isEqualTo(base);
  }

  @Test
  void carryAndDepositStopAtCapacityAndReturnTheRest() {
    GolemCargo.slotsOverride((GolemHandle golem) -> 1);
    int capacity = GolemCapacity.carry(handle);

    List<ItemRef> left = GolemCargo.carry(handle, List.of(GolemTestItems.stack(COBBLE, capacity - 10), GolemTestItems.stack(COBBLE, 30)));
    Optional<ItemRef> rest = GolemCargo.deposit(handle, GolemTestItems.stack(COBBLE, 5));

    assertThat(left).singleElement().satisfies((ItemRef item) -> assertThat(item.amount()).isEqualTo(20));
    assertThat(rest).hasValueSatisfying((ItemRef item) -> assertThat(item.amount()).isEqualTo(5));
    assertThat(new GolemCargo(handle).count()).isEqualTo(capacity);
  }

  @Test
  void dropWithCargoStoresPastCapacity() {
    GolemCargo.slotsOverride((GolemHandle golem) -> 1);
    int capacity = GolemCapacity.carry(handle);
    GolemCargo.carry(handle, List.of(GolemTestItems.stack(COBBLE, capacity)));

    GolemCargo.dropWithCargo(handle, GolemTestItems.stack(Id.minecraft("glass_bottle"), 1));

    assertThat(new GolemCargo(handle).count()).isEqualTo(capacity + 1);
  }
}
