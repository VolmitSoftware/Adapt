package art.arcane.adapt.content.mutation.pairs.enchanting;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Enchanting leading Taming, first ability: an enchanted book used on your pet binds Protection, Sharpness and Thorns
 * into its collar.
 */
public final class CollarBinding extends PairAbility<CollarBinding.Config> {
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id THORNS = Id.minecraft("thorns");
  private static final DataKey<String> COLLAR = DataKey.adapt("enchanting-collar", DataCodecs.STRING);
  private static final DataKey<Integer> BOOKS = DataKey.adapt("enchanting-collar-books", DataCodecs.INT);

  public CollarBinding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().booksByLevel, level), 1);
    statLore(v, Format.pc(getConfig().protectionPerLevel, 0), 2);
    statLore(v, Format.f(getConfig().bitePerLevel, 1), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof LivingRef pet) || !player.uuid().equals(pet.tameOwner())
        || getActiveLevel(player) <= 0 || !EnchantingPairKit.isChargeableBook(player.inventory().mainHand())) {
      return;
    }
    fire(player, pet, pet.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef pet)) {
      return Outcome.MISSED;
    }
    int books = pet.data().getOrDefault(BOOKS, 0);
    if (books >= byLevel(getConfig().booksByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef book = player.inventory().mainHand();
    Map<Id, Integer> collar = EnchantingPairKit.readLevels(pet.data().get(COLLAR));
    boolean bound = false;
    for (Map.Entry<Id, Integer> stored : book.storedEnchantments().entrySet()) {
      Id enchant = stored.getKey();
      if (enchant.equals(PROTECTION) || enchant.equals(SHARPNESS) || enchant.equals(THORNS)) {
        collar.merge(enchant, Math.max(1, stored.getValue()), Integer::sum);
        bound = true;
      }
    }
    if (!bound) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    pet.data().set(COLLAR, EnchantingPairKit.writeLevels(collar));
    pet.data().set(BOOKS, books + 1);
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    EnchantingCues.play(this, pet.location().add(0, 0.6D, 0), EnchantingDeclarations.CUE_COLLAR_BIND, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 16, 0, 0.4D, 0, 0.5D, 0.05D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.4F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    EntityRef victim = e.entity();
    if (e.damage() > 0D && victim.data().has(COLLAR) && ownerHolds(victim)) {
      int protection = EnchantingPairKit.readLevels(victim.data().get(COLLAR)).getOrDefault(PROTECTION, 0);
      if (protection > 0) {
        e.setDamage(e.damage() * (1D - Math.min(getConfig().maximumProtection, protection * getConfig().protectionPerLevel)));
      }
    }
    if (!(e instanceof EntityDamageByEntityEvent hit)) {
      return;
    }
    EntityRef biter = hit.damager();
    if (biter.data().has(COLLAR) && ownerHolds(biter)) {
      int sharpness = EnchantingPairKit.readLevels(biter.data().get(COLLAR)).getOrDefault(SHARPNESS, 0);
      e.setDamage(e.damage() + sharpness * getConfig().bitePerLevel);
    }
    if (victim.data().has(COLLAR) && biter instanceof LivingRef attacker && !attacker.uuid().equals(victim.tameOwner())
        && ownerHolds(victim)) {
      int thorns = EnchantingPairKit.readLevels(victim.data().get(COLLAR)).getOrDefault(THORNS, 0);
      if (thorns > 0) {
        attacker.damage(thorns * getConfig().thornsPerLevel, Id.minecraft("thorns"), victim);
      }
    }
  }

  private boolean ownerHolds(EntityRef pet) {
    UUID owner = pet.tameOwner();
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    return player != null && player.isOnline() && getActiveLevel(player) > 0;
  }

  @ConfigDescription("An enchanted book used on your pet binds Protection, Sharpness and Thorns into its collar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Books one pet can take at levels 1, 2 and 3.", impact = "Higher values let a pet stack more enchantments.")
    int[] booksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of damage each Protection level cuts.", impact = "Higher values make bound pets tougher.")
    double protectionPerLevel = 0.03D;
    @ConfigDoc(value = "Largest share of damage Protection can cut.", impact = "Higher values allow tougher pets.")
    double maximumProtection = 0.6D;
    @ConfigDoc(value = "Bite damage each Sharpness level adds.", impact = "Higher values make bound pets hit harder.")
    double bitePerLevel = 0.5D;
    @ConfigDoc(value = "Damage each Thorns level deals back to what attacks the pet.", impact = "Higher values punish attackers more.")
    double thornsPerLevel = 1D;
  }
}
