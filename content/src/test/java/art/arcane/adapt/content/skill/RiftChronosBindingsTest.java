package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosInstantRecall;
import art.arcane.adapt.content.adaptation.chronos.ChronosPocketWatch;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftDescent;
import art.arcane.adapt.content.adaptation.rift.RiftEnderchest;
import art.arcane.adapt.content.adaptation.rift.RiftInflatedPocketDimension;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RiftChronosBindingsTest {
  @Test
  void chronosBindingsFollowTheKeysTheirGesturesUseToday() {
    assertFollows(ChronosDeclarations.TRIGGER, VanillaAction.SWAP_HANDS, Gesture.PRESS);
    assertFollows(ChronosDeclarations.RECALL, VanillaAction.USE, Gesture.PRESS);
    assertFollows(ChronosDeclarations.POCKET_WATCH, VanillaAction.SNEAK, Gesture.HOLD);
    assertFollows(ChronosDeclarations.STASIS_SHARD, VanillaAction.USE, Gesture.PRESS);
    assertFollows(ChronosDeclarations.CLOCK, VanillaAction.USE, Gesture.PRESS);
    assertFollows(ChronosDeclarations.PEARL_STASIS, VanillaAction.SWAP_HANDS, Gesture.PRESS);
  }

  @Test
  void riftBindingsFollowTheKeysTheirGesturesUseToday() {
    assertFollows(RiftDeclarations.BLINK, VanillaAction.JUMP, Gesture.DOUBLE_TAP);
    assertFollows(RiftDeclarations.DESCENT, VanillaAction.SNEAK, Gesture.PRESS);
    assertFollows(RiftDeclarations.MAGNET, VanillaAction.SNEAK, Gesture.HOLD);
    assertFollows(RiftDeclarations.POCKET_REALM, VanillaAction.ATTACK, Gesture.PRESS);
    assertFollows(RiftDeclarations.ENDER_CHEST, VanillaAction.ATTACK, Gesture.PRESS);
    assertFollows(RiftDeclarations.POCKET_STORE, VanillaAction.DROP, Gesture.PRESS);
  }

  @Test
  void everyBindingIsListedUnderItsSkillWithItsOwnId() {
    List<Binding> chronos = List.of(ChronosDeclarations.TRIGGER, ChronosDeclarations.RECALL,
        ChronosDeclarations.POCKET_WATCH, ChronosDeclarations.STASIS_SHARD, ChronosDeclarations.CLOCK,
        ChronosDeclarations.PEARL_STASIS);
    List<Binding> rift = List.of(RiftDeclarations.BLINK, RiftDeclarations.DESCENT, RiftDeclarations.MAGNET,
        RiftDeclarations.POCKET_REALM, RiftDeclarations.ENDER_CHEST, RiftDeclarations.POCKET_STORE);
    assertThat(chronos).allMatch((Binding binding) -> binding.category().equals(ChronosDeclarations.SKILL)
        && binding.id().path().startsWith("chronos/"));
    assertThat(rift).allMatch((Binding binding) -> binding.category().equals(RiftDeclarations.SKILL)
        && binding.id().path().startsWith("rift/"));
    assertThat(chronos.stream().map(Binding::id).distinct().count()).isEqualTo(chronos.size());
    assertThat(rift.stream().map(Binding::id).distinct().count()).isEqualTo(rift.size());
  }

  @Test
  void everyBindingNamesTheAbilitiesItActivates() {
    assertThat(ChronosDeclarations.TRIGGER.owners()).contains(ChronosRewind.ID, SecondChance.ID,
        BindingOwners.pair("chronos", "architect", AbilitySlot.FIRST), BindingOwners.pair("chronos", "herbalism", AbilitySlot.FIRST));
    assertThat(ChronosDeclarations.RECALL.owners()).contains(ChronosInstantRecall.ID,
        BindingOwners.pair("chronos", "hunter", AbilitySlot.FIRST));
    assertThat(ChronosDeclarations.POCKET_WATCH.owners()).contains(ChronosPocketWatch.ID,
        BindingOwners.pair("chronos", "rift", AbilitySlot.THIRD));
    assertThat(ChronosDeclarations.STASIS_SHARD.owners()).containsExactly(ChronosStasisField.ID, FrozenMoment.ID);
    assertThat(ChronosDeclarations.CLOCK.owners()).contains(TimeLord.ID, BindingOwners.pair("chronos", "ranged", AbilitySlot.FIRST));
    assertThat(ChronosDeclarations.PEARL_STASIS.owners()).containsExactly(BindingOwners.pair("chronos", "rift", AbilitySlot.SECOND));
    assertThat(RiftDeclarations.BLINK.owners()).containsExactly(RiftBlink.ID);
    assertThat(RiftDeclarations.DESCENT.owners()).contains(RiftDescent.ID, Voidborn.ID,
        BindingOwners.pair("rift", "kinetics", AbilitySlot.THIRD));
    assertThat(RiftDeclarations.MAGNET.owners()).contains(RiftVoidMagnet.ID, PocketRealm.ID,
        BindingOwners.pair("rift", "enchanting", AbilitySlot.THIRD));
    assertThat(RiftDeclarations.POCKET_REALM.owners()).containsExactly(PocketRealm.ID);
    assertThat(RiftDeclarations.ENDER_CHEST.owners()).containsExactly(RiftEnderchest.ID);
    assertThat(RiftDeclarations.POCKET_STORE.owners()).containsExactly(RiftInflatedPocketDimension.ID);
  }

  private static void assertFollows(Binding binding, VanillaAction action, Gesture gesture) {
    assertThat(binding.follows()).isEqualTo(action);
    assertThat(binding.key()).isNull();
    assertThat(binding.gesture()).isEqualTo(gesture);
  }
}
