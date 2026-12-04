package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.content.adaptation.golemancy.upgraded.GrandOverseer;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;

import java.util.List;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TinkeredRepairsTest extends GolemAbilityTest {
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
    return AbilitySlot.THIRD;
  }

  @Test
  void mendingWithAnIngotYouCraftedHealsMore() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    assertThat(handler(TinkeredRepairs.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    rig.noKillReward(golem);
    ItemRef crafted = craft(FakeItem.of("iron_ingot"));
    bench.player.holding(crafted);

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(1.5D, 62D, 0.5D)));
    EntityRegainHealthEvent heal = bench.adapt.post(new EntityRegainHealthEvent(golem.mob(), 25D, EntityRegainHealthEvent.Reason.CUSTOM));

    assertThat(heal.amount()).isCloseTo(50D, within(1.0E-9D));
  }

  @Test
  void anIngotYouDidNotCraftHealsAsUsual() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    bench.player.holding(FakeItem.of("iron_ingot"));

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(1.5D, 62D, 0.5D)));
    EntityRegainHealthEvent heal = bench.adapt.post(new EntityRegainHealthEvent(golem.mob(), 25D, EntityRegainHealthEvent.Reason.CUSTOM));

    assertThat(heal.amount()).isEqualTo(25D);
  }

  private ItemRef craft(ItemRef result) {
    CraftItemEvent craft = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), Id.minecraft("iron_ingot"), CraftItemEvent.RecipeKind.SHAPELESS,
        List.of()));
    return craft.currentItem();
  }
}
