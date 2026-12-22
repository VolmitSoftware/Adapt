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
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;

/**
 * Enchanting leading Golemancy, first ability: an enchanted book used on your golem writes Sharpness, Protection or
 * Efficiency onto it, as extra attack, a damage cut and faster work.
 */
public final class GolemInscription extends PairAbility<GolemInscription.Config> {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Set<Id> WRITABLE = Set.of(SHARPNESS, PROTECTION, EFFICIENCY);
  private static final DataKey<String> INSCRIPTION = DataKey.adapt("enchanting-golem-inscription", DataCodecs.STRING);
  private static final DataKey<Double> STRENGTH = DataKey.adapt("enchanting-golem-inscription-strength", DataCodecs.DOUBLE);

  private final GolemWorkSpeed.Source speed = new GolemWorkSpeed.Source() {
    @Override
    public String id() {
      return getId().toString();
    }

    @Override
    public double intervalMultiplier(GolemHandle handle) {
      MobRef golem = handle.entity();
      int efficiency = golem == null ? 0 : inscribed(golem, EFFICIENCY);
      return 1D / (1D + (efficiency * getConfig().workSpeedPerLevel));
    }
  };

  public GolemInscription(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("written_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().enchantmentsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    GolemWorkSpeed.register(speed);
  }

  @Override
  public void unregister() {
    GolemWorkSpeed.unregister(speed);
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || getActiveLevel(player) <= 0
        || !EnchantingPairKit.isChargeableBook(player.inventory().mainHand()) || !GolemOwners.ownedBy(e.clicked(), player)) {
      return;
    }
    fire(player, null, e.clicked().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    EntityRef golem = e.clicked();
    PlayerRef player = use.player();
    ItemRef book = player.inventory().mainHand();
    Map<Id, Integer> written = EnchantingPairKit.readLevels(golem.data().get(INSCRIPTION));
    int room = byLevel(getConfig().enchantmentsByLevel, use.level());
    boolean wrote = false;
    for (Map.Entry<Id, Integer> stored : book.storedEnchantments().entrySet()) {
      Id enchant = stored.getKey();
      if (!WRITABLE.contains(enchant) || (!written.containsKey(enchant) && written.size() >= room)) {
        continue;
      }
      int level = Math.max(1, stored.getValue());
      if (written.getOrDefault(enchant, 0) < level) {
        written.put(enchant, level);
        wrote = true;
      }
    }
    if (!wrote) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    golem.data().set(INSCRIPTION, EnchantingPairKit.writeLevels(written));
    golem.data().set(STRENGTH, byLevel(getConfig().strengthByLevel, use.level()));
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    EnchantingCues.play(this, golem.location().add(0, 1D, 0), EnchantingDeclarations.CUE_GOLEM_INSCRIBE, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 18, 0, 0.6D, 0, 0.6D, 0.05D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    double cut = protectionCut(e.entity());
    if (cut > 0D && e.damage() > 0D) {
      e.setDamage(e.damage() * (1D - cut));
    }
    if (e instanceof EntityDamageByEntityEvent hit) {
      int sharpness = inscribed(hit.damager(), SHARPNESS);
      if (sharpness > 0) {
        e.setDamage(e.damage() + (sharpness * getConfig().attackPerLevel));
      }
    }
  }

  /** The share of damage the Protection written on {@code golem} cuts; 0 when it carries none. */
  double protectionCut(EntityRef golem) {
    return Math.min(getConfig().maximumProtection, inscribed(golem, PROTECTION) * getConfig().protectionPerLevel);
  }

  /** The Sharpness level written on {@code golem}, scaled by the strength it was written at. */
  static int sharpness(EntityRef golem) {
    return inscribed(golem, SHARPNESS);
  }

  /** Whether any enchantment is written on {@code golem}, a bound golem of an online owner. */
  static boolean carries(EntityRef golem) {
    String raw = golem.data().get(INSCRIPTION);
    return raw != null && !EnchantingPairKit.readLevels(raw).isEmpty() && GolemOwners.owner(golem) != null;
  }

  /** The level of {@code enchant} written on {@code golem}, scaled by the strength it was written at; 0 when unowned. */
  private static int inscribed(EntityRef golem, Id enchant) {
    String raw = golem.data().get(INSCRIPTION);
    if (raw == null || GolemOwners.owner(golem) == null) {
      return 0;
    }
    int level = EnchantingPairKit.readLevels(raw).getOrDefault(enchant, 0);
    return (int) Math.round(level * golem.data().getOrDefault(STRENGTH, 1D));
  }

  @ConfigDescription("An enchanted book used on your golem writes Sharpness, Protection or Efficiency onto it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantments one golem can hold at levels 1, 2 and 3.", impact = "Higher values let a golem carry more.")
    int[] enchantmentsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Strength written enchantments work at, at levels 1, 2 and 3.", impact = "Higher values make written enchantments stronger.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Attack damage each Sharpness level adds to the golem.", impact = "Higher values make golems hit harder.")
    double attackPerLevel = 1D;
    @ConfigDoc(value = "Share of damage each Protection level cuts from the golem.", impact = "Higher values make golems tougher.")
    double protectionPerLevel = 0.04D;
    @ConfigDoc(value = "Largest share of damage Protection can cut.", impact = "Higher values allow tougher golems.")
    double maximumProtection = 0.6D;
    @ConfigDoc(value = "Extra work speed each Efficiency level gives.", impact = "Higher values make golems work faster.")
    double workSpeedPerLevel = 0.1D;
  }
}
