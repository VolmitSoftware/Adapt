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
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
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

  private void home(GolemRig.Golem golem, String block) {
    bench.world.set(5, SignatureBench.Y, 5, block);
    when(golem.state().homeChest()).thenReturn(GolemAnchor.of(bench.world.uid(), 5, SignatureBench.Y, 5));
  }

  private void carrying(GolemRig.Golem golem, FakeItem item) {
    List<String> carried = new ArrayList<>(List.of(GolemState.encodeItem(item)));
    when(golem.state().carried()).thenReturn(carried);
    when(golem.handle().removeCarried(anyString())).thenReturn(true);
  }

  private void done(GolemRig.Golem golem) {
    GolemTask task = GolemTask.builder("pickup", GolemTarget.block(bench.world.uid(), 3, SignatureBench.Y, 3)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
