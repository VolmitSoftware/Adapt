package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;

/**
 * Enchanting leading Blocking, first ability: a shield takes Protection, Thorns, Sharpness, Fire Aspect, Knockback and
 * Unbreaking books. Sharpness strengthens the hits you land and what Mirror Guard reflects, Fire Aspect and Knockback
 * land on whatever you parry, Thorns answers blocked mob hits and Protection softens hits the shield does not cover.
 */
public final class RuneShield extends PairAbility<RuneShield.Config> {
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id THORNS = Id.minecraft("thorns");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final List<Id> BOOKS = List.of(PROTECTION, THORNS, SHARPNESS, FIRE_ASPECT, KNOCKBACK, UNBREAKING);

  private Subscription reflect = Subscription.NONE;

  public RuneShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxLevelByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().reflectPerSharpnessByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().fireTicksPerLevel * 50L, 0), 3);
    statLore(v, Format.f(getConfig().shovePerLevel, 1), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    reflect = MirrorGuard.onReflect(this::reflected);
  }

  @Override
  public void unregister() {
    reflect.cancel();
    reflect = Subscription.NONE;
    super.unregister();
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
    int cap = byLevel(getConfig().maxLevelByLevel, use.level());
    boolean wrote = false;
    for (Map.Entry<Id, Integer> stored : e.cursor().storedEnchantments().entrySet()) {
      Id enchant = stored.getKey();
      if (!BOOKS.contains(enchant)) {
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
    Fx.now(this, use.player().eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player())
        .particle(Particles.ENCHANT, 12, 0, 0, 0, 0.5D, 0.05D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.2F);
    return Outcome.QUIET;
  }

  /** Mirror Guard's melee return: Sharpness scales it, Fire Aspect burns and Knockback shoves the one parried. */
  private double reflected(PlayerRef guard, LivingRef attacker, double damage) {
    int level = getActiveLevel(guard);
    ItemRef shield = ShieldFlank.shield(guard);
    if (level <= 0 || !ShieldFlank.enchanted(shield) || !canDamageTarget(guard, attacker)) {
      return damage;
    }
    int sharpness = shield.enchantmentLevel(SHARPNESS);
    int fire = shield.enchantmentLevel(FIRE_ASPECT);
    int knockback = shield.enchantmentLevel(KNOCKBACK);
    if (fire > 0 && !attacker.fireImmune()) {
      attacker.setFireTicks(Math.max(attacker.fireTicks(), fire * getConfig().fireTicksPerLevel));
    }
    Vec3 away = attacker.location().position().subtract(guard.location().position()).withY(0D);
    if (knockback > 0 && away.lengthSquared() > 1.0E-6D) {
      Vec3 push = away.normalize().multiply(knockback * getConfig().shovePerLevel * getConfig().speedPerBlock);
      attacker.setVelocity(attacker.velocity().add(push.x(), getConfig().shoveLift, push.z()));
    }
    parryFx(guard, shield, away, fire > 0);
    return damage * (1D + sharpness * byLevel(getConfig().reflectPerSharpnessByLevel, level));
  }

  private void parryFx(PlayerRef guard, ItemRef shield, Vec3 away, boolean flame) {
    Hand hand = BlockingShields.isShield(guard.inventory().offHand()) ? Hand.OFF_HAND : Hand.MAIN_HAND;
    Loc face = FxAnchors.shield(guard, hand);
    FxArgs.Builder args = FxArgs.builder().integer("kind", mainEnchant(shield)).flag("flame", flame);
    if (away.lengthSquared() > 1.0E-6D) {
      args.vector("dir", away.normalize());
    }
    EnchantingCues.play(this, face, EnchantingDeclarations.CUE_SHIELD_RUNES, args.build(), FxPriority.COMBAT, guard,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 10, 0, 0, 0, 0.4D, 0.05D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.3F)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.1F, 1.8F));
  }

  /** The enchantment that colours the parry: the highest level on the shield, ties to the first book listed. */
  static int mainEnchant(ItemRef shield) {
    int best = BOOKS.size();
    int top = 0;
    for (int i = 0; i < BOOKS.size(); i++) {
      int level = shield.enchantmentLevel(BOOKS.get(i));
      if (level > top) {
        top = level;
        best = i;
      }
    }
    return best;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && defender.isBlocking() && getActiveLevel(defender) > 0) {
      guard(e, defender);
    }
    if (e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef attacker && getActiveLevel(attacker) > 0) {
      ItemRef off = attacker.inventory().offHand();
      int sharpness = BlockingShields.isShield(off) ? off.enchantmentLevel(SHARPNESS) : 0;
      if (sharpness > 0 && e.entity() instanceof LivingRef target) {
        e.setDamage(e.damage() + EnchantBoost.damageBonus(Map.of(SHARPNESS, sharpness), target, null,
            target instanceof PlayerRef));
      }
    }
  }

  private void guard(EntityDamageByEntityEvent e, PlayerRef defender) {
    ItemRef shield = ShieldFlank.shield(defender);
    if (shield == null) {
      return;
    }
    if (ShieldFlank.covered(defender, e.damager(), getConfig().frontArcAlignment)) {
      int thorns = shield.enchantmentLevel(THORNS);
      if (thorns > 0 && e.damager() instanceof LivingRef attacker && !(attacker instanceof PlayerRef)
          && canDamageTarget(defender, attacker)) {
        attacker.damage(thorns * getConfig().thornsPerLevel, THORNS, defender);
      }
      return;
    }
    int protection = shield.enchantmentLevel(PROTECTION);
    if (protection > 0) {
      ShieldFlank.cut(e, defender, protection * getConfig().protectionPerLevel, getConfig().maximumProtection);
    }
  }

  @ConfigDescription("A shield takes weapon and armor books, and its enchantments strengthen parries and soften hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest enchantment level a shield takes at levels 1, 2 and 3.", impact = "Higher values allow stronger shields.")
    int[] maxLevelByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra share of Mirror Guard's reflected melee damage per Sharpness level on the shield, at levels 1, 2 and 3.", impact = "Higher values make parries hit harder.")
    double[] reflectPerSharpnessByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Ticks a parried attacker burns for each Fire Aspect level.", impact = "Higher values burn parried attackers longer.")
    int fireTicksPerLevel = 80;
    @ConfigDoc(value = "Blocks a parried attacker is shoved for each Knockback level.", impact = "Higher values shove parried attackers farther.")
    double shovePerLevel = 1D;
    @ConfigDoc(value = "Velocity that moves a creature one block across the ground.", impact = "Higher values shove farther for the same Knockback.")
    double speedPerBlock = 0.4D;
    @ConfigDoc(value = "Upward velocity added to a shove.", impact = "Higher values lift shoved attackers more.")
    double shoveLift = 0.1D;
    @ConfigDoc(value = "Share of damage each shield Protection level cuts from hits the shield does not cover.", impact = "Higher values make flank hits weaker.")
    double protectionPerLevel = 0.04D;
    @ConfigDoc(value = "Largest share of damage shield Protection can cut.", impact = "Higher values allow safer shields.")
    double maximumProtection = 0.6D;
    @ConfigDoc(value = "Damage each shield Thorns level deals back to a mob whose hit the shield blocked.", impact = "Higher values punish attackers more.")
    double thornsPerLevel = 1D;
    @ConfigDoc(value = "Lowest alignment between your facing and an attacker for the shield to cover the hit; 0 is the half plane in front.", impact = "Higher values narrow the shield's front.")
    double frontArcAlignment = 0D;
  }
}
