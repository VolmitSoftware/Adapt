package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.pack.FakeMenuHost;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ItemDespawnEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Crafting, second ability: Unlost remembers destroyed crafted gear and recalls it for stored time. */
class UnlostTest {
  @TempDir
  Path data;

  private final FakeMenuHost menus = new FakeMenuHost();
  private SignatureBench bench;
  private Unlost unlost;

  @BeforeEach
  void start() {
    bench = new SignatureBench(TestPlatform.builder(data).menus(menus).build(),
        List.of(SkillChronos.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "crafting", AbilitySlot.SECOND, level);
    unlost = bench.handler("chronos", "crafting", AbilitySlot.SECOND, Unlost.class);
  }

  private ItemRef crafted(String type, PlayerRef by) {
    ItemRef item = FakeItem.tool(type, 250);
    if (by != null) {
      Forging.stamp(item, by);
    }
    return item;
  }

  private FakeItemEntity dropped(ItemRef item) {
    return bench.world.add(new FakeItemEntity(new Loc(bench.world, 2.5D, SignatureBench.Y, 2.5D), item));
  }

  private void destroy(ItemRef item, EntityRemoveEvent.Cause cause) {
    FakeItemEntity entity = dropped(item);
    bench.adapt.post(new EntityRemoveEvent(entity, cause));
    entity.remove();
    bench.advance(1);
  }

  private List<Id> types() {
    return unlost.remembered(bench.player).stream().map(ItemRef::type).toList();
  }

  @Test
  void aCraftedItemBurntInLavaIsRemembered() {
    learn(1);

    destroy(crafted("diamond_sword", bench.player), EntityRemoveEvent.Cause.DESTROYED);
    destroy(crafted("diamond_pickaxe", bench.player), EntityRemoveEvent.Cause.OUT_OF_WORLD);

    assertThat(types()).containsExactly(Id.minecraft("diamond_sword"), Id.minecraft("diamond_pickaxe"));
  }

  @Test
  void aDespawnedItemIsRemembered() {
    learn(1);
    FakeItemEntity entity = dropped(crafted("iron_axe", bench.player));

    bench.adapt.post(new ItemDespawnEvent(entity, entity.location()));
    bench.advance(1);

    assertThat(types()).containsExactly(Id.minecraft("iron_axe"));
  }

  @Test
  void aPickedUpItemIsNotRemembered() {
    learn(3);

    destroy(crafted("diamond_sword", bench.player), EntityRemoveEvent.Cause.PICKUP);
    destroy(crafted("diamond_sword", bench.player), EntityRemoveEvent.Cause.UNLOAD);

    assertThat(types()).isEmpty();
  }

  @Test
  void anItemStillLyingInTheWorldIsNotRemembered() {
    learn(3);
    FakeItemEntity entity = dropped(crafted("diamond_sword", bench.player));
    ItemDespawnEvent kept = new ItemDespawnEvent(entity, entity.location());
    kept.setCancelled(true);

    bench.adapt.post(kept);
    bench.advance(1);

    assertThat(types()).isEmpty();
  }

  @Test
  void itemsYouDidNotCraftAreIgnored() {
    learn(3);

    destroy(crafted("diamond_sword", null), EntityRemoveEvent.Cause.DESTROYED);
    destroy(crafted("diamond_sword", bench.platform.player("Smith", 5.5D, SignatureBench.Y, 5.5D)),
        EntityRemoveEvent.Cause.DESTROYED);
    destroy(FakeItem.of("diamond"), EntityRemoveEvent.Cause.DESTROYED);

    assertThat(types()).isEmpty();
  }

  @Test
  void listKeepsTheNewestUpToTheCap() {
    learn(1);
    for (String type : List.of("wooden_sword", "stone_sword", "iron_sword", "golden_sword")) {
      destroy(crafted(type, bench.player), EntityRemoveEvent.Cause.DESTROYED);
    }

    assertThat(types()).containsExactly(Id.minecraft("stone_sword"), Id.minecraft("iron_sword"),
        Id.minecraft("golden_sword"));
  }

  @Test
  void aHigherLevelRemembersMore() {
    learn(3);
    for (String type : List.of("wooden_sword", "stone_sword", "iron_sword", "golden_sword")) {
      destroy(crafted(type, bench.player), EntityRemoveEvent.Cause.DESTROYED);
    }

    assertThat(types()).hasSize(4);
  }

  @Test
  void recallReturnsTheExactItemOnce() {
    learn(1);
    destroy(crafted("diamond_sword", bench.player), EntityRemoveEvent.Cause.DESTROYED);
    bench.player.inventory().setItem(8, ChronoTimeBottle.withStoredSeconds(300D));
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && Unlost.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });

    assertThat(unlost.recall(bench.player, 0)).isTrue();

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("diamond_sword"));
    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(8))).isCloseTo(180D, within(1.0E-6D));
    assertThat(types()).isEmpty();
    assertThat(cues).hasSize(1);
    assertThat(unlost.recall(bench.player, 0)).isFalse();
    assertThat(bench.count(Id.minecraft("diamond_sword"))).isEqualTo(1);
  }

  @Test
  void theClockListsLostGearAsLinesOfThePage() {
    learn(1);
    destroy(crafted("diamond_sword", bench.player), EntityRemoveEvent.Cause.DESTROYED);
    bench.player.inventory().setMainHand(FakeItem.of("clock"));
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(menus.opened).hasSize(1);
    assertThat(menus.opened.getFirst().buttons().get(4).meta().role()).isEqualTo(MenuRole.ENTRY);
  }

  @Test
  void theCooldownHoldsTheNextRecall() {
    learn(3);
    destroy(crafted("diamond_sword", bench.player), EntityRemoveEvent.Cause.DESTROYED);
    destroy(crafted("iron_sword", bench.player), EntityRemoveEvent.Cause.DESTROYED);
    bench.player.inventory().setItem(8, ChronoTimeBottle.withStoredSeconds(300D));

    assertThat(unlost.recall(bench.player, 0)).isTrue();
    assertThat(bench.ready(unlost)).isFalse();
    assertThat(unlost.recall(bench.player, 0)).isFalse();
    assertThat(types()).containsExactly(Id.minecraft("iron_sword"));
  }

  @Test
  void withoutStoredTimeNothingIsRecalled() {
    learn(3);
    destroy(crafted("diamond_sword", bench.player), EntityRemoveEvent.Cause.DESTROYED);

    assertThat(unlost.recall(bench.player, 0)).isFalse();
    assertThat(types()).hasSize(1);
  }

  @Test
  void offlineOwnerGetsTheEntryOnLogin() {
    learn(1);
    ItemRef sword = crafted("diamond_sword", bench.player);
    bench.platform.host().quit(bench.player);

    bench.adapt.post(new EntityRemoveEvent(dropped(sword), EntityRemoveEvent.Cause.DESTROYED));
    bench.advance(1);
    bench.platform.host().join(bench.player);
    bench.player.setOnline(true);
    bench.adapt.post(new PlayerJoinEvent(bench.player));

    assertThat(types()).containsExactly(Id.minecraft("diamond_sword"));
  }
}
