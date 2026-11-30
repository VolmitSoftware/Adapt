package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MasterworkMergeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillCrafting.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private MasterworkMerge learn(int level) {
    Ground.setUp(bench, "crafting", AbilitySlot.SECOND, level, Map.of());
    return level > 0 ? bench.handler("excavation", "crafting", AbilitySlot.SECOND, MasterworkMerge.class) : null;
  }

  private int found(String type) {
    return bench.count(Id.minecraft(type));
  }

  private List<EntityRef> spawned(String type) {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity.type().equals(Id.minecraft(type)) && entity.isValid()) {
        found.add(entity);
      }
    }
    return found;
  }

  private art.arcane.adapt.platform.event.entity.EntityDeathEvent death(FakeLiving victim, EntityRef by,
                                                                    art.arcane.adapt.platform.entity.PlayerRef killer) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDeathEvent(victim, killer, by, by,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  @Test
  void aMergeOneToolOverTheOmniToolRoomGoesThrough() {
    learn(1);
    Ground.learn(bench, art.arcane.adapt.content.adaptation.excavation.ExcavationOmniTool.class, 1);
    art.arcane.adapt.content.item.multiItems.OmniTool omni = new art.arcane.adapt.content.item.multiItems.OmniTool();
    art.arcane.adapt.platform.item.ItemRef pair = omni.build(FakeItem.tool("iron_pickaxe", 250), FakeItem.tool("iron_axe", 250));

    art.arcane.adapt.platform.event.inventory.InventoryClickEvent e = click(pair, FakeItem.tool("iron_shovel", 250));

    assertThat(e.isCancelled()).isTrue();
    assertThat(omni.explode(e.currentItem())).hasSize(3);
  }

  @Test
  void withoutTheAbilityTheFullOmniToolRefuses() {
    learn(0);
    Ground.learn(bench, art.arcane.adapt.content.adaptation.excavation.ExcavationOmniTool.class, 1);
    art.arcane.adapt.content.item.multiItems.OmniTool omni = new art.arcane.adapt.content.item.multiItems.OmniTool();
    art.arcane.adapt.platform.item.ItemRef pair = omni.build(FakeItem.tool("iron_pickaxe", 250), FakeItem.tool("iron_axe", 250));

    art.arcane.adapt.platform.event.inventory.InventoryClickEvent e = click(pair, FakeItem.tool("iron_shovel", 250));

    assertThat(omni.explode(e.currentItem())).hasSize(2);
  }

  private art.arcane.adapt.platform.event.inventory.InventoryClickEvent click(art.arcane.adapt.platform.item.ItemRef current,
                                                art.arcane.adapt.platform.item.ItemRef cursor) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.inventory.InventoryClickEvent(bench.player, art.arcane.adapt.platform.event.inventory.InventoryKind.PLAYER,
        art.arcane.adapt.platform.event.inventory.InventoryKind.PLAYER, 9, 9, art.arcane.adapt.platform.event.inventory.SlotKind.CONTAINER,
        art.arcane.adapt.platform.menu.ClickKind.SHIFT_LEFT, art.arcane.adapt.platform.event.inventory.InventoryAction.MOVE_TO_OTHER_INVENTORY, -1,
        current, cursor));
  }
}
