package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DigSiteGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillDiscovery.class;
  }

  @Override
  String partner() {
    return "discovery";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aBreakerWithABrushWorksASuspiciousBlockOnceAndLeavesIt() {
    learn(3);
    DigSiteGolem dig = handler(DigSiteGolem.class);
    dig.getConfig().shareByLevel = new double[]{100D, 100D, 100D};
    rig.learn("discovery", DiscoveryArchaeologist.class, 3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, FakeItem.of("brush"));
    bench.world.set(4, SignatureBench.Y, 1, "suspicious_sand");

    done(golem, "break", 3, 0);
    int found = chest.contents().stream().filter((ItemRef item) -> item != null && !item.isEmpty()).toList().size();
    done(golem, "break", 3, 0);
    int after = chest.contents().stream().filter((ItemRef item) -> item != null && !item.isEmpty()).toList().size();

    assertThat(found).isEqualTo(2);
    assertThat(after).isEqualTo(found);
    assertThat(bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 1)).type().path()).isEqualTo("suspicious_sand");
  }

  @Test
  void aWorkedSiteStaysWorkedAfterAReload() {
    learn(3);
    DigSiteGolem dig = handler(DigSiteGolem.class);
    dig.getConfig().shareByLevel = new double[]{100D, 100D, 100D};
    rig.learn("discovery", DiscoveryArchaeologist.class, 3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, FakeItem.of("brush"));
    bench.world.set(4, SignatureBench.Y, 1, "suspicious_sand");
    done(golem, "break", 3, 0);
    int found = chest.contents().stream().filter((ItemRef item) -> item != null && !item.isEmpty()).toList().size();

    dig.unregister();
    GolemTask task = GolemTask.builder("break", GolemTarget.block(bench.world.uid(), 3, SignatureBench.Y, 0)).build();
    dig.on(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
    int after = chest.contents().stream().filter((ItemRef item) -> item != null && !item.isEmpty()).toList().size();

    assertThat(after).isEqualTo(found);
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
