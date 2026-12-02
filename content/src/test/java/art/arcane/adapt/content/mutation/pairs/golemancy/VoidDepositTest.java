package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VoidDepositTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillRift.class;
  }

  @Override
  String partner() {
    return "rift";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aGolemHomedOnAnEnderChestDeliversIntoYours() {
    learn(1);
    assertThat(handler(VoidDeposit.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    home(golem, "ender_chest");
    carrying(golem, FakeItem.of("cobblestone"));

    done(golem);

    assertThat(bench.player.enderChest().contains(Id.minecraft("cobblestone"), 1)).isTrue();
  }

  @Test
  void aGolemHomedOnAChestKeepsItsCargo() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    home(golem, "chest");
    carrying(golem, FakeItem.of("cobblestone"));

    done(golem);

    assertThat(bench.player.enderChest().contains(Id.minecraft("cobblestone"), 1)).isFalse();
  }

  @Test
  void aStackThatOnlyPartlyFitsMovesOnceAndTheRestStaysCarried() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    home(golem, "ender_chest");
    FakeInventory ender = (FakeInventory) bench.player.enderChest();
    for (int index = 0; index < ender.storageSlots() - 1; index++) {
      ender.setItem(ender.storageSlot(index), FakeItem.of("dirt").copyWithAmount(64));
    }
    ender.setItem(ender.storageSlot(ender.storageSlots() - 1), FakeItem.of("cobblestone"));
    List<String> carried = carrying(golem, FakeItem.of("cobblestone").copyWithAmount(64));

    done(golem);
    done(golem);

    int inEnder = ender.contents().stream().filter((ItemRef i) -> i.type().equals(Id.minecraft("cobblestone")))
        .mapToInt(ItemRef::amount).sum();
    int stillCarried = carried.stream().map(GolemState::decodeItem).mapToInt(ItemRef::amount).sum();
    assertThat(inEnder + stillCarried).isEqualTo(65);
    assertThat(inEnder).isEqualTo(64);
  }

  private void home(GolemRig.Golem golem, String block) {
    bench.world.set(5, SignatureBench.Y, 5, block);
    when(golem.state().homeChest()).thenReturn(GolemAnchor.of(bench.world.uid(), 5, SignatureBench.Y, 5));
  }

  private List<String> carrying(GolemRig.Golem golem, ItemRef item) {
    List<String> carried = new ArrayList<>(List.of(GolemState.encodeItem(item)));
    when(golem.state().carried()).thenReturn(carried);
    when(golem.handle().removeCarried(anyString())).thenAnswer(invocation -> carried.remove((String) invocation.getArgument(0)));
    doAnswer(invocation -> {
      List<String> next = new ArrayList<>(invocation.getArgument(0));
      carried.clear();
      carried.addAll(next);
      return null;
    }).when(golem.handle()).setCarriedEncoded(anyList());
    return carried;
  }

  private void done(GolemRig.Golem golem) {
    GolemTask task = GolemTask.builder("pickup", GolemTarget.block(bench.world.uid(), 3, SignatureBench.Y, 3)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
