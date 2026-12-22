package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Excavation leading Enchanting, third ability: grave soil you dig while wearing or carrying a cursed item draws the
 * curse down into it. Every so many digs one cursed item loses its curses, the rest of its enchantments kept.
 */
public final class BuriedCurse extends PairAbility<BuriedCurse.Config> {
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
      EquipmentSlot.LEGS, EquipmentSlot.FEET);
  private static final int STORAGE = 36;
  private final Map<UUID, Integer> digs = new ConcurrentHashMap<>();

  private record Target(ItemRef item, Consumer<ItemRef> put) {
  }

  public BuriedCurse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().digsPerCleanseByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (!Digging.shovelDig(e) || !ExcavationFinds.isGraveSoil(block.type()) || Mutations.farmed(block)
        || getActiveLevel(player) <= 0 || cursedTarget(player) == null) {
      return;
    }
    int needed = byLevel(getConfig().digsPerCleanseByLevel, getActiveLevel(player));
    int counted = digs.merge(player.uuid(), 1, Integer::sum);
    if (counted >= needed) {
      digs.remove(player.uuid());
      fire(player, null, block.location(), false, new Dug(block.center(), block.type(), block.state()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    digs.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Dug dug = context(Dug.class);
    Target target = cursedTarget(use.player());
    if (dug == null || target == null) {
      return Outcome.MISSED;
    }
    ItemRef clean = EnchantingCurseCleansing.stripCurses(target.item());
    clean.setAmount(target.item().amount());
    target.put().accept(clean);
    HudStatus.show(use.player(), this, Text.key(PairMessages.signatureKey(getSlot()) + ".cleansed")
        .with("item", Format.capitalizeWords(clean.type().path().replace('_', ' ')).trim()));
    PlayerRef player = use.player();
    ExcavationFidelity.cue(this, dug.center(), "curse_surface", FxArgs.builder().id("block", dug.block())
            .vector("into", dug.center().position().subtract(player.eyeLocation().position())).build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player)
            .particle(Particles.ENCHANT, 6, 0, 0.6D, 0, 0.2D, 0.3D)
            .particle(Particles.blockCrack(dug.state()), 6, 0, -0.3D, 0, 0.25D, 0.05D));
    return Outcome.INSTANT;
  }

  /** The cleansing dig: the dug cell's centre and the block it took. */
  private record Dug(Loc center, Id block, BlockStateRef state) {
  }

  /** The first cursed item that is not a book: worn armor, off hand, main hand, hotbar, then the rest. */
  private static @Nullable Target cursedTarget(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    for (EquipmentSlot slot : ARMOR) {
      ItemRef item = inventory.armor(slot);
      if (cleansable(item)) {
        return new Target(item, (ItemRef clean) -> inventory.setArmor(slot, clean));
      }
    }
    if (cleansable(inventory.offHand())) {
      return new Target(inventory.offHand(), inventory::setOffHand);
    }
    if (cleansable(inventory.mainHand())) {
      return new Target(inventory.mainHand(), inventory::setMainHand);
    }
    for (int slot = 0; slot < Math.min(STORAGE, inventory.size()); slot++) {
      ItemRef item = inventory.item(slot);
      if (cleansable(item)) {
        int at = slot;
        return new Target(item, (ItemRef clean) -> inventory.setItem(at, clean));
      }
    }
    return null;
  }

  private static boolean cleansable(@Nullable ItemRef item) {
    return item != null && !ENCHANTED_BOOK.equals(item.type()) && EnchantingCurseCleansing.hasStrippableCurse(item);
  }

  @ConfigDescription("Digging grave soil while you wear or carry a cursed item strips its curses after enough digs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Grave-soil digs per cleansed item at levels 1, 2 and 3.", impact = "Lower values cleanse sooner.")
    int[] digsPerCleanseByLevel = {24, 14, 7};
  }
}
