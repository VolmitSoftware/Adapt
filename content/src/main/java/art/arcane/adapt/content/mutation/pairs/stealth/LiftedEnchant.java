package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;

/**
 * Stealth leading Enchanting, first ability: an unseen hit on a mob wearing or holding enchanted gear lifts its highest
 * enchantment onto a book in your inventory, and the mob's item loses it. Once per mob. Gear the mob picked up, such as
 * a player's dropped sword, is left alone.
 */
public final class LiftedEnchant extends PairAbility<LiftedEnchant.Config> {
  private static final DataKey<Byte> LIFTED = DataKey.adapt("stealth_enchant_lifted", DataCodecs.BYTE);
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final EquipmentSlot[] GEAR = {EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
      EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  /** Vanilla marks gear a mob picked up with a drop chance above 1, so it always drops back. */
  private static final float PICKED_UP_DROP_CHANCE = 1F;

  public LiftedEnchant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().levelsLostByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob) || mob.data().has(LIFTED)
        || !StealthKit.unseenBy(combat.attacker(), mob)) {
      return;
    }
    fire(combat.attacker(), mob, mob.location(), Mutations.farmed(combat.attacker(), mob));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mob = use.target();
    PlayerRef player = use.player();
    if (mob == null) {
      return Outcome.MISSED;
    }
    EquipmentSlot bestSlot = null;
    Id bestEnchant = null;
    int bestLevel = 0;
    for (EquipmentSlot slot : GEAR) {
      ItemRef item = mob.equipment(slot);
      if (item == null || item.isEmpty() || mob.equipmentDropChance(slot) > PICKED_UP_DROP_CHANCE) {
        continue;
      }
      for (Map.Entry<Id, Integer> enchant : item.enchantments().entrySet()) {
        if (enchant.getValue() > bestLevel) {
          bestSlot = slot;
          bestEnchant = enchant.getKey();
          bestLevel = enchant.getValue();
        }
      }
    }
    int lifted = bestLevel - byLevel(getConfig().levelsLostByLevel, use.level());
    if (bestSlot == null || lifted <= 0) {
      return Outcome.MISSED;
    }
    mob.data().set(LIFTED, (byte) 1);
    ItemRef item = mob.equipment(bestSlot);
    item.removeEnchantment(bestEnchant);
    mob.setEquipment(bestSlot, item);
    ItemRef book = AdaptApi.platform().host().items().create(BOOK);
    book.setStoredEnchantment(bestEnchant, lifted);
    UnarmedFx.flyIn(book, mob.eyeLocation(), player);
    for (ItemRef left : player.inventory().addItem(book)) {
      player.world().dropItem(player.location().position(), left);
    }
    Loc gear = mob.location().add(0, 1, 0);
    cue(gear, new FxCue(StealthDeclarations.cue("enchant_lift"), StealthFx.toward(gear, player.eyeLocation()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.ENCHANT, 12, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An unseen hit lifts the highest enchantment off a mob's gear onto a book for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantment levels lost on the way to the book at levels 1, 2 and 3.", impact = "Lower values give stronger books.")
    int[] levelsLostByLevel = {1, 0, 0};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
