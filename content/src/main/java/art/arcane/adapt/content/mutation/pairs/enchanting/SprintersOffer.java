package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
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
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Agility, first ability: enchanting boots or leggings can stamp a landing roll on them, and while
 * worn the stamp takes part of every fall, whatever the wearer has learned.
 */
public final class SprintersOffer extends PairAbility<SprintersOffer.Config> {
  private static final DataKey<Integer> STAMP = DataKey.adapt("enchanting-sprinter-stamp", DataCodecs.INT);

  public SprintersOffer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().stampChanceByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().fallCutByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || e.enchantsToAdd().isEmpty()
        || !(ItemKinds.isBoots(e.item()) || ItemKinds.isLeggings(e.item())) || e.item().data().has(STAMP)) {
      return;
    }
    fire(player, null, e.table().location().add(0.5D, 1D, 0.5D), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(EnchantItemEvent.class) == null
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().stampChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    InventoryRef menu = player.openMenuInventory();
    AdaptApi.scheduler().runEntity(player, () -> stamp(player, menu, level), 1L);
    EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_SPRINT_STAMP, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 8, 0, 0.3D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  /** Stamps the enchanted piece still sitting in the table the next tick, once the enchantments are on it. */
  private static void stamp(PlayerRef player, InventoryRef menu, int level) {
    if (menu == null || !menu.equals(player.openMenuInventory())) {
      return;
    }
    ItemRef piece = menu.item(0);
    if (!ItemKinds.isItem(piece) || piece.data().has(STAMP)) {
      return;
    }
    ItemRef stamped = piece.copy();
    stamped.data().set(STAMP, level);
    if (EnchantingCues.registered()) {
      EnchantingDeclarations.LANDING_STAMP.write(stamped, "I".repeat(Math.max(1, Math.min(level, 3))));
    }
    menu.setItem(0, stamped);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || e.damage() <= 0D || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    int stamp = Math.max(stampOf(player.equipment(EquipmentSlot.FEET)), stampOf(player.equipment(EquipmentSlot.LEGS)));
    if (stamp > 0) {
      e.setDamage(e.damage() * (1D - byLevel(getConfig().fallCutByLevel, stamp)));
      EnchantingCues.play(this, player.location(), EnchantingDeclarations.CUE_FEATHER_LAND,
          FxArgs.builder().flag("scuff", true).id("p", AdaptParticles.DUSTWAVE.type()).integer("count", 6).build(), FxPriority.AMBIENT, player,
          (FxEmitter ignored) -> {
          });
    }
  }

  private static int stampOf(ItemRef worn) {
    return ItemKinds.isItem(worn) ? worn.data().getOrDefault(STAMP, 0) : 0;
  }

  @ConfigDescription("Enchanting boots or leggings can stamp a landing roll on them that softens every fall while worn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an enchant on boots or leggings stamps them, at levels 1, 2 and 3.", impact = "Higher values stamp more pieces.")
    double[] stampChanceByLevel = {1D / 3D, 0.5D, 1D};
    @ConfigDoc(value = "Share of fall damage a stamped piece takes, by the level it was stamped at.", impact = "Higher values soften falls more.")
    double[] fallCutByLevel = {0.15D, 0.25D, 0.35D};
  }
}
