package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingScripts;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Enchanting leading Kinetics, first ability: Feather Falling, Knockback and Protection books clicked onto a mace become
 * Density, Wind Burst and Breach, reaching past the vanilla maximum through {@link EnchantingScripts}. A mace may hold
 * Density and Breach together; against players only the one that adds more acts, at its vanilla maximum.
 */
public final class WeightedBooks extends PairAbility<WeightedBooks.Config> {
  private static final Id DENSITY = EnchantBoost.DENSITY;
  private static final Id BREACH = EnchantBoost.BREACH;
  private static final Id WIND_BURST = Id.minecraft("wind_burst");
  private static final Map<Id, Id> CONVERSIONS = Map.of(
      EnchantBoost.FEATHER_FALLING, DENSITY,
      Id.minecraft("knockback"), WIND_BURST,
      EnchantBoost.PROTECTION, BREACH);
  private static final Id SOUND_SMASH_AIR = Id.minecraft("item.mace.smash_air");
  private static final int SEARCH_STEPS = 40;

  public WeightedBooks(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + bonus(DENSITY, level), 1);
    statLore(v, "+" + bonus(WIND_BURST, level), 2);
    statLore(v, "+" + bonus(BREACH, level), 3);
  }

  private int bonus(Id enchantment, int level) {
    Config c = getConfig();
    return byLevel(DENSITY.equals(enchantment) ? c.densityBonusByLevel
        : WIND_BURST.equals(enchantment) ? c.windBurstBonusByLevel : c.breachBonusByLevel, level);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !EnchantingPairKit.isBookClick(e) || !ItemKinds.isMace(e.currentItem())) {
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
    ItemRef mace = e.currentItem().copy();
    boolean converted = false;
    for (Map.Entry<Id, Integer> stored : e.cursor().storedEnchantments().entrySet()) {
      Id into = CONVERSIONS.get(stored.getKey());
      if (into != null && convert(mace, into, Math.max(1, stored.getValue()), use.level())) {
        converted = true;
      }
    }
    if (!converted) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    e.setCurrentItem(mace);
    e.setCursor(AdaptApi.platform().host().items().empty());
    PlayerRef player = use.player();
    AdaptApi.scheduler().runEntity(player, () -> EnchantingScripts.settle(player), 1L);
    sink(player);
    return Outcome.QUIET;
  }

  /** Writes {@code into} at the book's level plus the ability's bonus, the part above vanilla as a script entry. */
  private boolean convert(ItemRef mace, Id into, int bookLevel, int level) {
    int vanilla = AdaptApi.platform().host().registries().enchantmentMaxLevel(into);
    int ceiling = vanilla + getConfig().pastVanillaMax;
    int wanted = Math.min(ceiling, bookLevel + bonus(into, level));
    if (mace.enchantmentLevel(into) >= wanted) {
      return false;
    }
    int base = Math.min(wanted, vanilla);
    boolean changed = false;
    if (mace.enchantmentLevel(into) < base) {
      mace.setEnchantment(into, base);
      changed = true;
    }
    int over = wanted - vanilla;
    if (over > 0 && EnchantingScripts.add(mace, into, over, getId(), neededLevel(into, bookLevel, wanted, ceiling), null, 0L)) {
      changed = true;
    }
    return changed;
  }

  /** The lowest ability level whose bonus reaches {@code wanted} for this book. */
  private int neededLevel(Id into, int bookLevel, int wanted, int ceiling) {
    for (int level = 1; level < 3; level++) {
      if (Math.min(ceiling, bookLevel + bonus(into, level)) >= wanted) {
        return level;
      }
    }
    return 3;
  }

  /**
   * Against a player a mace holding Density and Breach lands as the larger of the two alone at vanilla maximum: Density
   * keeps its fall bonus at full armor, Breach keeps its armor cut on the plain smash.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef victim) || !(e.damager() instanceof PlayerRef attacker)
        || e.damage() <= 0D || attacker.fallDistance() <= MaceSmash.SMASH_FALL) {
      return;
    }
    ItemRef mace = attacker.inventory().mainHand();
    int density = ItemKinds.isMace(mace) ? mace.enchantmentLevel(DENSITY) : 0;
    int breach = ItemKinds.isMace(mace) ? mace.enchantmentLevel(BREACH) : 0;
    if (density <= 0 || breach <= 0) {
      return;
    }
    double fall = attacker.fallDistance();
    double armor = victim.attributeValue(Attributes.ARMOR);
    double toughnessValue = victim.attributeValue(Attributes.ARMOR_TOUGHNESS);
    double toughness = Double.isFinite(toughnessValue) ? Math.max(0D, toughnessValue) : 0D;
    int densityCap = Math.min(density, vanillaMax(DENSITY));
    int breachCap = Math.min(breach, vanillaMax(BREACH));
    double actualRaw = MaceSmash.MACE_DAMAGE + MaceSmash.bonus(fall, density);
    double plainRaw = MaceSmash.MACE_DAMAGE + MaceSmash.bonus(fall, 0);
    double densityRaw = MaceSmash.MACE_DAMAGE + MaceSmash.bonus(fall, densityCap);
    double breachOpen = armor * (1D - EnchantBoost.breachShare(breach));
    double densityLands = CombatMath.armorReduced(densityRaw, armor, toughness);
    double breachLands = CombatMath.armorReduced(plainRaw, armor * (1D - EnchantBoost.breachShare(breachCap)), toughness);
    double targetRaw = densityLands >= breachLands ? rawForLanding(densityLands, breachOpen, toughness, densityRaw) : plainRaw;
    double factor = targetRaw / actualRaw;
    if (factor < 1D) {
      e.setDamage(e.damage() * factor);
    }
  }

  private static int vanillaMax(Id enchantment) {
    return AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
  }

  /** The raw damage that lands as {@code lands} against armor opened to {@code armor}, within {@code ceiling}. */
  private static double rawForLanding(double lands, double armor, double toughness, double ceiling) {
    double low = 0D;
    double high = Math.max(ceiling, lands) * 5D;
    for (int i = 0; i < SEARCH_STEPS; i++) {
      double middle = (low + high) / 2D;
      if (CombatMath.armorReduced(middle, armor, toughness) < lands) {
        low = middle;
      } else {
        high = middle;
      }
    }
    return Math.min(ceiling, high);
  }

  private void sink(PlayerRef player) {
    Loc at = player.eyeLocation();
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_MACE_WEIGHT, FxArgs.builder().vector("direction",
            player.location().direction().withY(0D)).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 8, 0D, 0.2D, 0D, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.4F, 0.6F)
            .sound(SOUND_SMASH_AIR, 0.3F, 1.2F));
    EnchantingPairKit.packRise(this, at.add(player.location().direction().multiply(0.5D)), player, PackLook.GLYPH, SkillMaterial.ENCHANTING_DARK_INK,
        new Vec3(0.3D, 0.3D, 0.3D), -0.3D, 8);
  }

  @ConfigDescription("Feather Falling, Knockback and Protection books clicked onto a mace become Density, Wind Burst and Breach, past their maximums at higher levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels added to a converted Feather Falling book's Density at levels 1, 2 and 3.", impact = "Higher values allow heavier smashes.")
    int[] densityBonusByLevel = {0, 1, 2};
    @ConfigDoc(value = "Levels added to a converted Knockback book's Wind Burst at levels 1, 2 and 3.", impact = "Higher values allow higher bounces.")
    int[] windBurstBonusByLevel = {0, 1, 2};
    @ConfigDoc(value = "Levels added to a converted Protection book's Breach at levels 1, 2 and 3.", impact = "Higher values allow deeper armor cuts.")
    int[] breachBonusByLevel = {0, 0, 1};
    @ConfigDoc(value = "Most levels past the vanilla maximum a converted enchantment may reach.", impact = "Higher values lift the Density, Wind Burst and Breach ceilings.")
    int pastVanillaMax = 1;
  }
}
