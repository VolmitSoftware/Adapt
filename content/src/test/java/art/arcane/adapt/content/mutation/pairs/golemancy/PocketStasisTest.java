package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.golem.item.DormantGolem;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PocketStasisTest extends GolemAbilityTest {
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
    return AbilitySlot.SECOND;
  }

  @Test
  void aPackedGolemGoesIntoYourEnderChestOnce() {
    learn(1);
    PocketStasis pocket = handler(PocketStasis.class);
    bench.player.inventory().addItem(dormant(bench.player.uuid()));

    pocket.pulse(bench.player);
    bench.advance(2);
    assertThat(bench.player.enderChest().contents().stream().anyMatch((ItemRef item) -> item != null && !item.isEmpty())).isTrue();

    InventoryRef ender = bench.player.enderChest();
    int slot = 0;
    while (ender.item(slot) == null || ender.item(slot).isEmpty()) {
      slot++;
    }
    ItemRef taken = ender.item(slot);
    ender.clear(slot);
    bench.player.inventory().addItem(taken);
    pocket.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.player.enderChest().contents().stream().noneMatch((ItemRef item) -> item != null && !item.isEmpty())).isTrue();
  }

  private static ItemRef dormant(UUID owner) {
    return GolemItems.dormantGolem(new DormantGolem(new PackedGolem(UUID.randomUUID(), owner, "{}"), Id.minecraft("iron_block"),
        List.of(GolemCoreType.GUARDIAN), List.of(), 100D, 100D));
  }
}
