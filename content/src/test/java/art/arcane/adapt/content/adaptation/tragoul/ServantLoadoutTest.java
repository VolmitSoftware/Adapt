package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ServantLoadoutTest {
  private final WorldRef world = mock(WorldRef.class);

  @Test
  void eachOfFiveServantsReadsItsOwnSlotAndGolemancyExtrasTakeSlotsOneAndTwo() {
    assertThat(TragoulPreferences.SLOTS).hasSize(5);
    assertThat(TragoulPreferences.slot(0)).isSameAs(TragoulPreferences.SLOT_ONE);
    assertThat(TragoulPreferences.slot(1)).isSameAs(TragoulPreferences.SLOT_TWO);
    assertThat(TragoulPreferences.slot(2)).isSameAs(TragoulPreferences.SLOT_THREE);
    assertThat(TragoulPreferences.slot(3)).isSameAs(TragoulPreferences.SLOT_FOUR);
    assertThat(TragoulPreferences.slot(4)).isSameAs(TragoulPreferences.SLOT_FIVE);
    assertThat(TragoulPreferences.slot(5)).isSameAs(TragoulPreferences.SLOT_ONE);
    assertThat(TragoulPreferences.slot(6)).isSameAs(TragoulPreferences.SLOT_TWO);
  }

  @Test
  void theDefaultLoadoutCyclesThroughTheRoles() {
    assertThat(TragoulPreferences.SLOTS).extracting(PlayerPreference::defaultValue)
        .containsExactly(ServantRole.GUARD, ServantRole.BOWMAN, ServantRole.BERSERKER, ServantRole.GUARD, ServantRole.BOWMAN);
  }

  @Test
  void everySlotOffersEveryRoleAndUnlocksWithTheLevelThatAllowsThatManyServants() {
    for (int slot = 0; slot < TragoulPreferences.SLOTS.size(); slot++) {
      PlayerPreference<ServantRole> preference = TragoulPreferences.SLOTS.get(slot);
      assertThat(preference.id()).isEqualTo("servant-slot-" + (slot + 1));
      assertThat(preference.choices()).extracting(PlayerPreference.Choice::value).containsExactly(ServantRole.values());
      for (PlayerPreference.Choice<ServantRole> choice : preference.choices()) {
        assertThat(choice.minimumLevel()).isEqualTo(slot + 1);
      }
    }
  }

  @Test
  void aNewServantFillsTheLowestSlotNoLivingServantHolds() {
    assertThat(ServantRoles.freeSlot(List.of())).isZero();
    assertThat(ServantRoles.freeSlot(List.of(0))).isEqualTo(1);
    assertThat(ServantRoles.freeSlot(List.of(0, 1))).isEqualTo(2);
    assertThat(ServantRoles.freeSlot(List.of(1, 2))).isZero();
    assertThat(ServantRoles.freeSlot(Set.of(0, 2))).isEqualTo(1);
    assertThat(ServantRoles.freeSlot(List.of(0, 1, 2))).isEqualTo(3);
  }

  @Test
  void rolesCycleInMenuOrderAndALockedSlotRefusesEveryOtherRole() {
    assertThat(ServantRole.GUARD.next()).isEqualTo(ServantRole.BOWMAN);
    assertThat(ServantRole.BOWMAN.next()).isEqualTo(ServantRole.BERSERKER);
    assertThat(ServantRole.BERSERKER.next()).isEqualTo(ServantRole.GUARD);
    assertThat(TragoulSkeletalServant.nextRole(ServantRole.GUARD, (ServantRole role) -> true)).isEqualTo(ServantRole.BOWMAN);
    assertThat(TragoulSkeletalServant.nextRole(ServantRole.GUARD, (ServantRole role) -> role == ServantRole.BERSERKER))
        .isEqualTo(ServantRole.BERSERKER);
    assertThat(TragoulSkeletalServant.nextRole(ServantRole.GUARD, (ServantRole role) -> false)).isNull();
  }

  @Test
  void aGuardsShieldCoversSixtyDegreesEitherSideOfWhereItFaces() {
    Loc facingSouth = new Loc(world, 0D, 64D, 0D, 0F, 0F);
    assertThat(ServantRoles.inFront(facingSouth, new Loc(world, 0D, 64D, 5D))).isTrue();
    assertThat(ServantRoles.inFront(facingSouth, new Loc(world, 4D, 64D, 5D))).isTrue();
    assertThat(ServantRoles.inFront(facingSouth, new Loc(world, 5D, 64D, 0D))).isFalse();
    assertThat(ServantRoles.inFront(facingSouth, new Loc(world, 0D, 64D, -5D))).isFalse();
    Loc facingWest = new Loc(world, 0D, 64D, 0D, 90F, 0F);
    assertThat(ServantRoles.inFront(facingWest, new Loc(world, -5D, 64D, 0D))).isTrue();
    assertThat(ServantRoles.inFront(facingWest, new Loc(world, 5D, 64D, 0D))).isFalse();
  }

  @Test
  void guardsLeashToTheirOwnerAndBowmenStepAwayFromWhatClosesIn() {
    assertThat(ServantRoles.strayed(81D, 8D)).isTrue();
    assertThat(ServantRoles.strayed(49D, 8D)).isFalse();
    assertThat(ServantRoles.strayed(10_000D, 0D)).isFalse();
    assertThat(ServantRoles.strayed(Double.NaN, 8D)).isFalse();
    assertThat(ServantRoles.crowded(9D, 5D)).isTrue();
    assertThat(ServantRoles.crowded(36D, 5D)).isFalse();
    assertThat(ServantRoles.crowded(1D, 0D)).isFalse();

    Loc away = ServantRoles.retreatFrom(new Loc(world, 0D, 64D, 0D), new Loc(world, 3D, 64D, 0D));
    assertThat(away.x()).isEqualTo(-6D);
    assertThat(away.z()).isZero();
  }

}
