package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;

class ScrapperGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillCrafting.class;
  }

  @Override
  String partner() {
    return "crafting";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aGathererWithShearsTakesApartADamagedPickaxe() {
    learn(1);
    assertThat(handler(ScrapperGolem.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, FakeItem.of("shears"));
    FakeItem pickaxe = FakeItem.tool("diamond_pickaxe", 1561);
    pickaxe.setDamage(100);
    carrying(golem);

    try (MockedStatic<GolemState> codec = mockStatic(GolemState.class, CALLS_REAL_METHODS)) {
      codec.when(() -> GolemState.decodeItem("pickaxe")).thenReturn(pickaxe);
      done(golem, "pickup", 3, 3);
    }

    assertThat(chest.contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void withoutShearsTheToolStaysInTheCargo() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem pickaxe = FakeItem.tool("diamond_pickaxe", 1561);
    pickaxe.setDamage(100);
    carrying(golem);

    done(golem, "pickup", 3, 3);

    assertThat(chest.contains(Id.minecraft("diamond"), 1)).isFalse();
  }

  private void carrying(GolemRig.Golem golem) {
    List<String> carried = new ArrayList<>(List.of("pickaxe"));
    when(golem.state().carried()).thenReturn(carried);
    when(golem.handle().removeCarried(anyString())).thenReturn(true);
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
