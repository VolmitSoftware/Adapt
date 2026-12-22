package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Unarmed, first ability: Hand Wraps add fist damage and wear down. */
class HandWrapsTest {
  @TempDir
  Path data;

  private CraftingBench craft;
  private final Set<Id> shown = new HashSet<>();

  @BeforeEach
  void start() {
    AdaptPorts.install(LayerPort.class, new LayerPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean show(EntityRef entity, LayerSpec spec) {
        shown.add(spec.layer());
        return true;
      }

      @Override
      public void hide(EntityRef entity, Id layer) {
        shown.remove(layer);
      }
    });
    craft = new CraftingBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    craft.close();
    AdaptPorts.uninstall(LayerPort.class);
  }

  @Test
  void wrapsSwappedIntoTheOffHandShowOnTheArmBeforeAnyPunch() {
    craft.ability(AbilitySlot.FIRST, 1, HandWraps.class);
    craft.bench.player.inventory().setOffHand(Wraps.create(96));

    craft.bench.adapt.post(new PlayerSwapHandItemsEvent(craft.bench.player, FakeItem.empty(), Wraps.create(96)));
    craft.bench.advance(2);

    assertThat(shown).contains(CraftingDeclarations.LAYER_HAND_WRAPS).doesNotContain(CraftingDeclarations.LAYER_HAND_WRAPS_FRAYED);
  }

  @Test
  void wrapsNearlyWornThroughShowFrayed() {
    craft.ability(AbilitySlot.FIRST, 1, HandWraps.class);
    craft.bench.player.inventory().setOffHand(Wraps.withLeft(Wraps.create(96), 10));

    craft.bench.adapt.post(new PlayerSwapHandItemsEvent(craft.bench.player, FakeItem.empty(), craft.bench.player.inventory().offHand()));
    craft.bench.advance(2);

    assertThat(shown).contains(CraftingDeclarations.LAYER_HAND_WRAPS_FRAYED).doesNotContain(CraftingDeclarations.LAYER_HAND_WRAPS);
  }

  @Test
  void takingTheWrapsOffHidesThem() {
    craft.ability(AbilitySlot.FIRST, 1, HandWraps.class);
    craft.bench.player.inventory().setOffHand(Wraps.create(96));
    craft.bench.adapt.post(new PlayerSwapHandItemsEvent(craft.bench.player, FakeItem.empty(), Wraps.create(96)));
    craft.bench.advance(2);
    craft.bench.player.inventory().setOffHand(FakeItem.empty());

    craft.bench.adapt.post(new PlayerSwapHandItemsEvent(craft.bench.player, Wraps.create(96), FakeItem.empty()));
    craft.bench.advance(2);

    assertThat(shown).doesNotContain(CraftingDeclarations.LAYER_HAND_WRAPS, CraftingDeclarations.LAYER_HAND_WRAPS_FRAYED);
  }

  @Test
  void wrapsAddOneDamageAndWearAPunch() {
    craft.ability(AbilitySlot.FIRST, 1, HandWraps.class);
    craft.bench.player.inventory().setOffHand(Wraps.create(10));
    double plain = 2D;

    double hit = WrapsBench.punch(craft).damage();

    assertThat(hit).isGreaterThanOrEqualTo(plain + 1D - 1.0E-9D);
    assertThat(Wraps.left(craft.bench.player.inventory().offHand())).isEqualTo(9);
  }

  @Test
  void theCraftedWrapsComeOutWhole() {
    craft.ability(AbilitySlot.FIRST, 1, HandWraps.class);

    assertThat(Wraps.left(craft.prepare(CraftingBench.item("leather"), HandWraps.RECIPE).result())).isEqualTo(96);
  }

  @Test
  void wornOutWrapsAddNothing() {
    HandWraps wraps = craft.ability(AbilitySlot.FIRST, 3, HandWraps.class);
    craft.bench.player.inventory().setOffHand(Wraps.withLeft(Wraps.create(10), 0));
    double withWorn = WrapsBench.punch(craft).damage();
    craft.bench.player.inventory().setOffHand(Wraps.create(10));

    assertThat(WrapsBench.punch(craft).damage() - withWorn).isCloseTo(PairAbility.byLevel(wraps.getConfig().damageByLevel, 3), within(1.0E-9D));
  }
}
