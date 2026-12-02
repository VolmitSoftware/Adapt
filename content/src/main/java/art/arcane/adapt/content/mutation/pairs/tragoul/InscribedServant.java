package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;

/**
 * TragOul leading Enchanting, third ability: a servant raised while you hold an enchanted book in your off hand takes
 * enchantments from it onto its weapon for as long as it lives. The book is not used up.
 */
public final class InscribedServant extends ServantRaiseAbility<InscribedServant.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");

  public InscribedServant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().enchantmentsByLevel, level), 1);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    ItemRef book = player.inventory().offHand();
    return book != null && !book.isEmpty() && BOOK.equals(book.type()) && !book.storedEnchantments().isEmpty();
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    ItemRef book = use.player().inventory().offHand();
    if (servant == null || !servant.isValid() || book == null || !BOOK.equals(book.type())) {
      return Outcome.MISSED;
    }
    ItemRef weapon = servant.equipment(EquipmentSlot.MAIN_HAND);
    if (weapon == null || weapon.isEmpty()) {
      return Outcome.MISSED;
    }
    ItemRef inscribed = weapon.copy();
    int left = byLevel(getConfig().enchantmentsByLevel, use.level());
    for (Map.Entry<Id, Integer> enchantment : book.storedEnchantments().entrySet()) {
      if (left <= 0) {
        break;
      }
      if (inscribed.enchantmentLevel(enchantment.getKey()) < enchantment.getValue()) {
        inscribed.setEnchantment(enchantment.getKey(), enchantment.getValue());
        left--;
      }
    }
    if (left == byLevel(getConfig().enchantmentsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    servant.setEquipment(EquipmentSlot.MAIN_HAND, inscribed);
    servant.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0F);
    PlayerRef player = use.player();
    Vec3 facing = player.eyeLocation().direction();
    Loc offHand = player.location().add((-facing.z() * 0.4D) + (facing.x() * 0.3D), 1.1D,
        (facing.x() * 0.4D) + (facing.z() * 0.3D));
    Loc blade = servant.location().add(0, 1.2D, 0);
    TragoulCues.play(this, blade, TragOulDeclarations.CUE_INSCRIBE, TragoulCues.toward(blade, offHand).build(),
        FxPriority.GAMEPLAY, player, (FxEmitter fx) -> fx
            .burst(Particles.ENCHANT, 20, 0.5D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A servant raised with an enchanted book in your off hand takes its enchantments onto its weapon.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantments carried from the book at levels 1, 2 and 3.", impact = "Higher values make inscribed servants stronger.")
    int[] enchantmentsByLevel = {1, 1, 2};
  }
}
