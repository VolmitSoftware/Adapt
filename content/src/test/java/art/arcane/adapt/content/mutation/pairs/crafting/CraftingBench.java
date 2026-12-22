package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.UpgradeDeclaration;
import art.arcane.adapt.engine.mutation.kit.Kits;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A {@link SignatureBench} for abilities Crafting leads, with the crafting grid steps their tests repeat. */
final class CraftingBench {
  final SignatureBench bench;
  private final String partner;

  CraftingBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner) {
    this(data, partnerSkill, partner, List.of());
  }

  /** A bench that also registers {@code others}, for tests that need their items or handlers. */
  CraftingBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner,
                List<Class<? extends SimpleSkill<?>>> others) {
    this.partner = partner;
    List<Class<? extends SimpleSkill<?>>> skills = new ArrayList<>(List.of(SkillCrafting.class, partnerSkill));
    skills.addAll(others);
    bench = new SignatureBench(data, skills);
  }

  void close() {
    bench.close();
  }

  /** Learns the ability in {@code slot} at {@code level} and returns its handler. */
  <S extends Signature<?>> S ability(AbilitySlot slot, int level, Class<S> type) {
    bench.ability("crafting", partner, slot, level);
    return bench.handler("crafting", partner, slot, type);
  }

  /** Mutates the pair without learning any ability. */
  void mutateOnly() {
    bench.kit.mutate("crafting", partner);
  }

  /**
   * Learns {@code id} of {@code skill} at {@code level} as a player of the pair holds it: the upgrade that stands in
   * for it once the skill is mutated, or the original itself when no upgrade does. Returns the original.
   */
  <A extends Adaptation<?>> A learn(String skill, String id, int level, Class<A> type) {
    Id original = Id.adapt(id);
    Adaptation<?> held = bench.registry.getAdaptation(original);
    for (UpgradeDeclaration upgrade : Kits.of(bench.registry.getSkill(skill)).upgrades()) {
      if (upgrade.sources().contains(original)) {
        held = bench.registry.getAdaptation(upgrade.id());
      }
    }
    bench.profile.getData().getSkillLine(skill).setAdaptation(held, level);
    return type.cast(bench.registry.getAdaptation(original));
  }

  PrepareItemCraftEvent prepare(ItemRef result, Id recipe, ItemRef... matrix) {
    return bench.adapt.post(new PrepareItemCraftEvent(bench.player, grid(matrix), recipe,
        CraftItemEvent.RecipeKind.SHAPED, false, result));
  }

  CraftItemEvent craft(ItemRef result, Id recipe, ItemRef... matrix) {
    return craft(ClickKind.LEFT, InventoryAction.PICKUP_ALL, result, recipe, matrix);
  }

  CraftItemEvent shiftCraft(ItemRef result, Id recipe, ItemRef... matrix) {
    return craft(ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, result, recipe, matrix);
  }

  CraftItemEvent craft(ClickKind click, InventoryAction action, ItemRef result, Id recipe, ItemRef... matrix) {
    return bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, click, action, -1, result,
        FakeItem.empty(), recipe, CraftItemEvent.RecipeKind.SHAPED, grid(matrix)));
  }

  /** A full craft: the click, then the crafted report with whatever the click left in the result slot. */
  ItemRef take(ItemRef result, Id recipe, ItemRef... matrix) {
    return complete(craft(result, recipe, matrix)).currentItem();
  }

  CraftItemEvent complete(CraftItemEvent click) {
    if (!click.isCancelled()) {
      bench.adapt.post(new ItemCraftedEvent(bench.player, click.currentItem().copy(), click.recipeKey()));
    }
    bench.advance(1);
    return click;
  }

  /** A dropped stack three blocks ahead, at eye height. */
  ItemEntityRef dropAhead(ItemRef item) {
    return bench.world.dropItem(new Vec3(0.5D, 61D, 3.5D), item);
  }

  /** Removes every dropped stack. */
  void clearDrops() {
    for (FakeItemEntity item : bench.world.items()) {
      item.remove();
    }
  }

  /** A sneaking right-click at the air with {@code held} in the main hand. */
  PlayerInteractEvent sneakUse(ItemRef held) {
    bench.player.holding(held);
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        held, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** A right-click at the air with {@code held} in the main hand. */
  PlayerInteractEvent use(ItemRef held) {
    bench.player.holding(held);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        held, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  static ItemRef item(String path) {
    return FakeItem.of(path);
  }

  static ItemRef item(String path, int amount) {
    ItemRef item = FakeItem.of(path);
    item.setAmount(amount);
    return item;
  }

  private static List<ItemRef> grid(ItemRef... matrix) {
    List<ItemRef> cells = new ArrayList<>(Arrays.asList(matrix));
    while (cells.size() < 9) {
      cells.add(FakeItem.empty());
    }
    return cells;
  }

  /** Every cue {@code cue} sent from now on, as the effect events the engine posts for it. */
  List<AdaptEffectEvent> cues(Id cue) {
    List<AdaptEffectEvent> seen = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (cue.equals(event.cue())) {
        seen.add(event);
      }
    });
    return seen;
  }
}
