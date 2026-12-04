package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Enchanting leading Blocking, first ability: Protection, Thorns and Sharpness books can be clicked onto a shield.
 * Protection and Thorns work while it is raised, and Sharpness adds to the hits you land with the shield in your
 * off hand.
 */
public final class RuneShield extends PairAbility<RuneShield.Config> {
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id THORNS = Id.minecraft("thorns");
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  public RuneShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().levelCapByLevel, level), 1);
    statLore(v, getConfig().thornsLevel, 2);
    statLore(v, getConfig().sharpnessLevel, 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !EnchantingPairKit.isBookClick(e) || !BlockingShields.isShield(e.currentItem())
        || e.currentItem().amount() != 1) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent e = context(InventoryClickEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ItemRef shield = e.currentItem().copy();
    int cap = byLevel(getConfig().levelCapByLevel, use.level());
    boolean wrote = false;
    for (Map.Entry<Id, Integer> stored : e.cursor().storedEnchantments().entrySet()) {
      Id enchant = stored.getKey();
      if (!allowed(enchant, use.level())) {
        continue;
      }
      int level = Math.min(cap, Math.max(1, stored.getValue()));
      if (shield.enchantmentLevel(enchant) < level) {
        shield.setEnchantment(enchant, level);
        wrote = true;
      }
    }
    if (!wrote) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    e.setCurrentItem(shield);
    e.setCursor(AdaptApi.platform().host().items().empty());
    EnchantingCues.play(this, use.player().eyeLocation(), EnchantingDeclarations.CUE_SHIELD_RUNES, EnchantingCues.facing(use.player()), FxPriority.TRANSITION, use.player(),
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 12, 0, 0, 0, 0.5D, 0.05D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  private boolean allowed(Id enchant, int level) {
    return enchant.equals(PROTECTION) || (enchant.equals(THORNS) && level >= getConfig().thornsLevel)
        || (enchant.equals(SHARPNESS) && level >= getConfig().sharpnessLevel);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && defender.isBlocking()) {
      ItemRef shield = shield(defender);
      int protection = shield == null ? 0 : shield.enchantmentLevel(PROTECTION);
      if (protection > 0) {
        e.setDamage(e.damage() * (1D - Math.min(getConfig().maximumProtection, protection * getConfig().protectionPerLevel)));
      }
      int thorns = shield == null ? 0 : shield.enchantmentLevel(THORNS);
      if (thorns > 0 && e.damager() instanceof LivingRef attacker && !(attacker instanceof PlayerRef)) {
        attacker.damage(thorns * getConfig().thornsPerLevel, THORNS, defender);
      }
    }
    if (e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef attacker) {
      ItemRef off = attacker.inventory().offHand();
      int sharpness = BlockingShields.isShield(off) ? off.enchantmentLevel(SHARPNESS) : 0;
      if (sharpness > 0) {
        e.setDamage(e.damage() + 0.5D + (0.5D * sharpness));
      }
    }
  }

  private static @Nullable ItemRef shield(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    if (BlockingShields.isShield(off)) {
      return off;
    }
    ItemRef main = player.inventory().mainHand();
    return BlockingShields.isShield(main) ? main : null;
  }

  @ConfigDescription("Protection, Thorns and Sharpness books can be clicked onto a shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest enchantment level a shield takes at levels 1, 2 and 3.", impact = "Higher values allow stronger shields.")
    int[] levelCapByLevel = {2, 3, 4};
    @ConfigDoc(value = "Level from which Thorns books apply.", impact = "Lower values allow Thorns sooner.")
    int thornsLevel = 2;
    @ConfigDoc(value = "Level from which Sharpness books apply.", impact = "Lower values allow Sharpness sooner.")
    int sharpnessLevel = 3;
    @ConfigDoc(value = "Share of damage each Protection level cuts while the shield is raised.", impact = "Higher values make raised shields safer.")
    double protectionPerLevel = 0.04D;
    @ConfigDoc(value = "Largest share of damage shield Protection can cut.", impact = "Higher values allow safer shields.")
    double maximumProtection = 0.6D;
    @ConfigDoc(value = "Damage each shield Thorns level deals back while raised.", impact = "Higher values punish attackers more.")
    double thornsPerLevel = 1D;
  }
}
