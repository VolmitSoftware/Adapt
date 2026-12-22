package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.DeepFortune;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

class FortuneAnglersTest extends GolemAbilityTest {
  private static final List<Id> CATCHES = List.of(Id.minecraft("cod"), Id.minecraft("salmon"), Id.minecraft("tropical_fish"));

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillSeaborne.class;
  }

  @Override
  String partner() {
    return "seaborne";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void anAnglerRollsAnExtraCatchWithYourFishersFantasy() {
    learn(1);
    FortuneAnglers anglers = handler(FortuneAnglers.class);
    anglers.getConfig().chancePerFantasyLevel = 10D;
    rig.learn("seaborne", DeepFortune.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.ANGLER, 3.5D, 0.5D);
    rig.homeChest(golem, 8, 8);
    List<String> cargo = cargo(golem, FakeItem.of("salmon"));

    done(golem, "fish", 3, 3);

    assertThat(cargo).hasSize(2);
    assertThat(CATCHES).contains(GolemState.decodeItem(cargo.get(1)).type());
    assertThat(anglers.waitMultiplier(golem.handle())).isCloseTo(0.85D, within(1.0E-9D));
  }

  @Test
  void theExtraCatchRidesHomeWithTheCatchInsteadOfSkippingToTheChest() {
    learn(1);
    handler(FortuneAnglers.class).getConfig().chancePerFantasyLevel = 10D;
    rig.learn("seaborne", DeepFortune.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.ANGLER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    cargo(golem, FakeItem.of("salmon"));

    done(golem, "fish", 3, 3);

    assertThat(chest.contents().stream().anyMatch((ItemRef item) -> item != null && !item.isEmpty())).isFalse();
    assertThat(bench.player.heardSounds()).contains(Sounds.BLOCK_CONDUIT_ACTIVATE);
  }

  @Test
  void withoutFishersFantasyNoExtraCatchComes() {
    learn(3);
    FortuneAnglers anglers = handler(FortuneAnglers.class);
    anglers.getConfig().chancePerFantasyLevel = 10D;
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.ANGLER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);

    done(golem, "fish", 3, 3);

    assertThat(chest.contents().stream().anyMatch((ItemRef item) -> item != null && !item.isEmpty())).isFalse();
    assertThat(anglers.waitMultiplier(golem.handle())).isEqualTo(1D);
  }

  /** The golem's carried stacks, starting with {@code caught}, kept as the handle stores them. */
  private static List<String> cargo(GolemRig.Golem golem, ItemRef caught) {
    List<String> carried = new ArrayList<>(List.of(GolemState.encodeItem(caught)));
    when(golem.state().carried()).thenAnswer(invocation -> List.copyOf(carried));
    doAnswer(invocation -> {
      List<String> stored = invocation.getArgument(0);
      carried.clear();
      carried.addAll(stored);
      return null;
    }).when(golem.handle()).setCarriedEncoded(anyList());
    return carried;
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
