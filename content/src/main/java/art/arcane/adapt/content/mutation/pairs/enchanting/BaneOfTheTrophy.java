package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Enchanting leading Hunter, first ability: enchanting a weapon with a Trophy Skinner head in your off hand uses the
 * head up and leaves a bane for that kind of mob on the weapon.
 */
public final class BaneOfTheTrophy extends PairAbility<BaneOfTheTrophy.Config> {
  private static final DataKey<String> BANE = DataKey.adapt("enchanting-trophy-bane", DataCodecs.STRING);
  private static final DataKey<Integer> BANE_LEVEL = DataKey.adapt("enchanting-trophy-bane-level", DataCodecs.INT);

  public BaneOfTheTrophy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || e.enchantsToAdd().isEmpty() || !ItemKinds.isMelee(e.item()) || e.item().data().has(BANE)
        || species(player.inventory().offHand()) == null) {
      return;
    }
    fire(player, null, e.table().location().add(0.5D, 1D, 0.5D), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    String species = species(player.inventory().offHand());
    InventoryRef menu = player.openMenuInventory();
    if (species == null || menu == null || context(EnchantItemEvent.class) == null) {
      return Outcome.MISSED;
    }
    ItemRef head = player.inventory().offHand().copy();
    head.setAmount(head.amount() - 1);
    player.inventory().setOffHand(head.amount() <= 0 ? AdaptApi.platform().host().items().empty() : head);
    int level = use.level();
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef weapon = menu.equals(player.openMenuInventory()) ? menu.item(0) : null;
      if (ItemKinds.isItem(weapon) && !weapon.data().has(BANE)) {
        ItemRef baned = weapon.copy();
        baned.data().set(BANE, species);
        baned.data().set(BANE_LEVEL, level);
        if (EnchantingCues.registered()) {
          EnchantingDeclarations.TROPHY_BANE.write(baned, species + ":" + level);
        }
        menu.setItem(0, baned);
      }
    }, 1L);
    EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_GLYPH_BURN,
        FxArgs.builder().entity("holder", player.uuid()).text("hand", "off").build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx.particle(Particles.SOUL, 10, 0, 0.3D, 0, 0.4D, 0.02D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    ItemRef weapon = player.inventory().mainHand();
    String bane = ItemKinds.isItem(weapon) ? weapon.data().get(BANE) : null;
    if (bane != null && bane.equals(speciesOf(e.entity().type()))) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, weapon.data().getOrDefault(BANE_LEVEL, 1))));
    }
  }

  /** The kind of mob a Trophy Skinner head stands for. */
  private static @Nullable String species(@Nullable ItemRef head) {
    if (!ItemKinds.isItem(head) || !head.type().isMinecraft()) {
      return null;
    }
    return switch (head.type().path()) {
      case "zombie_head" -> "zombie";
      case "skeleton_skull" -> "skeleton";
      case "wither_skeleton_skull" -> "wither_skeleton";
      case "creeper_head" -> "creeper";
      case "piglin_head" -> "piglin";
      default -> null;
    };
  }

  /** The kind a mob counts as, grouped the way Trophy Skinner groups its heads. */
  private static @Nullable String speciesOf(Id type) {
    if (!type.isMinecraft()) {
      return null;
    }
    return switch (type.path()) {
      case "zombie", "husk", "drowned", "frostbite", "zombified_piglin" -> "zombie";
      case "skeleton", "stray", "bogged" -> "skeleton";
      case "wither_skeleton" -> "wither_skeleton";
      case "creeper" -> "creeper";
      case "piglin", "piglin_brute" -> "piglin";
      default -> null;
    };
  }

  @ConfigDescription("Enchanting a weapon with a Trophy Skinner head in your off hand gives it a bane for that mob.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage the bane deals to its kind of mob, by the level it was made at.", impact = "Higher values hit that mob harder.")
    double[] bonusByLevel = {0.2D, 0.35D, 0.5D};
  }
}
