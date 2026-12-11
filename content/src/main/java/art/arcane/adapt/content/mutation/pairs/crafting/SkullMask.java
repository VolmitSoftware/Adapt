package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingSkulls;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;

/**
 * Crafting leading Stealth, third ability: a mob head you craft with Craftable Skulls is a mask. Wearing it, mobs of
 * its kind do not notice you, as if Silent Step hid you, until you come close or strike one.
 */
public final class SkullMask extends PairAbility<SkullMask.Config> {
  private static final Map<String, Set<String>> KINDS = Map.of(
      "zombie_head", Set.of("zombie", "husk", "drowned", "frostbite", "zombie_villager"),
      "skeleton_skull", Set.of("skeleton", "stray", "bogged"),
      "creeper_head", Set.of("creeper"),
      "wither_skeleton_skull", Set.of("wither_skeleton"),
      "piglin_head", Set.of("piglin", "piglin_brute"));

  public SkullMask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
    requires(StealthCore.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().noticeDistanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result != null && !result.isEmpty() && result.type().isMinecraft() && KINDS.containsKey(result.type().path())
        && getActiveLevel(e.player()) > 0 && Parents.learned(e.player(), CraftingSkulls.ID)) {
      ItemRef mask = result.copy();
      Forging.stamp(mask, e.player());
      ItemVariants.apply(mask, ItemVariants.SKULL_MASK);
      e.setResult(mask);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || e.entity() instanceof PlayerRef
        || e.reason() == EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !masks(player.inventory().armor(EquipmentSlot.HEAD), player, e.entity().type())) {
      return;
    }
    double notice = byLevel(getConfig().noticeDistanceByLevel, level);
    if (e.entity().location().distanceSquared(player.location()) <= notice * notice
        || !Parents.learned(player, StealthCore.ID)) {
      return;
    }
    if (fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  /** Whether {@code head} is a mask {@code player} crafted that hides them from a mob of {@code kind}. */
  static boolean masks(ItemRef head, PlayerRef player, Id kind) {
    if (head == null || head.isEmpty() || !head.type().isMinecraft() || !kind.isMinecraft()
        || !Forging.craftedBy(head, player)) {
      return false;
    }
    Set<String> kinds = KINDS.get(head.type().path());
    return kinds != null && kinds.contains(kind.path());
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mob head you craft hides you from mobs of its kind until you come close or strike one.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks within which a mob of the mask's kind still notices you at levels 1, 2 and 3.", impact = "Lower values let you walk closer unseen.")
    double[] noticeDistanceByLevel = {8D, 5D, 2D};
  }
}
