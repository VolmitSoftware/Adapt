package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemEquipRule;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.gui.GolemGui;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Crafting leading Golemancy, first ability: golems wear a weapon and armor their owner crafted. The gear's own
 * attribute modifiers give damage, armor and toughness while it is worn; each hit adds the weapon's damage
 * enchantments, Fire Aspect and Knockback, and the gear wears down as the golem fights.
 */
public final class GolemArmory extends PairAbility<GolemArmory.Config> {
  private static final GolemEquipmentSlot WEAPON = GolemEquipmentSlot.MAIN_HAND;
  private static final GolemEquipmentSlot[] ARMOR = {
      GolemEquipmentSlot.HELMET, GolemEquipmentSlot.CHESTPLATE, GolemEquipmentSlot.LEGGINGS, GolemEquipmentSlot.BOOTS
  };
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private final Id rule = Id.adapt("crafting/golem_armory");

  public GolemArmory(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_horse_armor"));
    GolemGui.contributeEquipRule(rule, this::admits);
  }

  @Override
  public void unregister() {
    GolemEquipRule.remove(rule);
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().armorSlotsByLevel, level), 1);
  }

  /** Bone bodies take any gear on their own; the other bodies take the owner's marked weapon and armor, slots by level. */
  boolean admits(GolemHandle golem, GolemEquipmentSlot slot, ItemRef item) {
    PlayerRef owner = AdaptApi.platform().host().player(golem.owner());
    if (owner == null || golem.body() == GolemBody.BONE || !Forging.craftedBy(item, owner)) {
      return false;
    }
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return false;
    }
    if (slot == WEAPON) {
      return ItemKinds.isMelee(item) && golem.state().held() == null;
    }
    return isArmor(slot) && worn(golem) < byLevel(getConfig().armorSlotsByLevel, level);
  }

  /** Sneak right-click your golem with a marked weapon or armor piece to hand it over; with an empty hand to take all back. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || e.hand() != Hand.MAIN_HAND || !player.isSneaking() || !(e.clicked() instanceof MobRef body)
        || getActiveLevel(player) <= 0) {
      return;
    }
    GolemHandle golem = GolemancyRuntime.handle(body).orElse(null);
    if (golem == null || !player.uuid().equals(golem.owner()) || golem.isDormant() || golem.body() == GolemBody.BONE
        || !UseDebounce.mayUse(e)) {
      return;
    }
    ItemRef held = player.inventory().mainHand();
    GolemEquipmentSlot slot = held == null || held.isEmpty() ? null : slotFor(golem, held);
    if (slot != null && !admits(golem, slot, held)) {
      slot = null;
    }
    boolean strip = (held == null || held.isEmpty()) && !armory(golem).isEmpty()
        && !golem.state().equipment().containsKey(GolemEquipmentSlot.OFF_HAND);
    if (slot == null && !strip) {
      return;
    }
    UseDebounce.bound(e);
    e.setCancelled(true);
    fire(player, body, body.location(), false, slot == null ? new Strip(golem) : new Give(golem, slot, held));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Give give = context(Give.class);
    if (give != null) {
      ItemRef one = give.item().copyWithAmount(1);
      if (!give.golem().equip(give.slot(), one)) {
        return Outcome.MISSED;
      }
      int left = give.item().amount() - 1;
      player.inventory().setMainHand(left <= 0 ? give.item().copyWithAmount(0) : give.item().copyWithAmount(left));
      showPlate(give.golem());
      equipped(player, give.golem(), one);
      return Outcome.QUIET;
    }
    Strip strip = context(Strip.class);
    if (strip != null) {
      for (GolemEquipmentSlot slot : armory(strip.golem())) {
        String stored = strip.golem().state().equipment().get(slot);
        Optional<ItemRef> back = stored == null ? Optional.empty() : strip.golem().unequip(slot, stored);
        back.ifPresent((ItemRef item) -> Refunds.give(player, item));
      }
      showPlate(strip.golem());
      return Outcome.QUIET;
    }
    Strike strike = context(Strike.class);
    return strike == null ? Outcome.MISSED : strike(player, strike);
  }

  /** The golem's hit gains the weapon's damage enchantments, Fire Aspect and Knockback, and the weapon wears. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    GolemHandle golem = GolemancyRuntime.handle(e.damager()).orElse(null);
    PlayerRef owner = golem == null ? null : AdaptApi.platform().host().player(golem.owner());
    ItemRef weapon = golem == null ? null : stored(golem, WEAPON);
    if (owner == null || weapon == null || getActiveLevel(owner) <= 0 || !Forging.craftedBy(weapon, owner)
        || !TargetRules.harmable(this, owner, victim)) {
      return;
    }
    fire(owner, victim, victim.location(), false, new Strike(golem, weapon, victim, e));
  }

  private Outcome strike(PlayerRef owner, Strike strike) {
    ItemRef weapon = strike.weapon();
    LivingRef victim = strike.victim();
    double bonus = EnchantBoost.damageBonus(weapon, victim);
    strike.hit().setDamage(strike.hit().damage() + bonus);
    int fire = weapon.enchantmentLevel(FIRE_ASPECT);
    if (fire > 0) {
      victim.setFireTicks(Math.max(victim.fireTicks(), fire * getConfig().fireTicksPerLevel));
    }
    int knock = weapon.enchantmentLevel(KNOCKBACK);
    Vec3 away = victim.location().position().subtract(strike.golem().entity().location().position()).withY(0D);
    if (knock > 0 && away.lengthSquared() > 1.0E-6D) {
      victim.setVelocity(victim.velocity().add(away.normalize().multiply(knock * getConfig().knockbackPerLevel)));
    }
    if (strike.golem().body() != GolemBody.BONE) {
      wear(owner, strike.golem(), WEAPON, ItemKinds.isSword(weapon) ? 1 : 2);
    }
    if (bonus > 0D || fire > 0 || knock > 0) {
      cue(victim.location().add(0D, victim.height() * 0.6D, 0D), new FxCue(CraftingPairCues.GOLEM_ARMORY, FxArgs.builder()
              .text("kind", "hit").id("item", weapon.type()).flag("fire", fire > 0).build()), FxPriority.COMBAT,
          FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.burst(Particles.ENCHANT, getConfig().fallbackSparkles, 0.3D));
    }
    return Outcome.QUIET;
  }

  /** Armor on iron, copper and frost bodies wears with every hit the golem takes; bone bodies wear through their own rule. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D) {
      return;
    }
    GolemHandle golem = GolemancyRuntime.handle(e.entity()).filter((GolemHandle h) -> h.body() != GolemBody.BONE).orElse(null);
    PlayerRef owner = golem == null ? null : AdaptApi.platform().host().player(golem.owner());
    if (owner == null) {
      return;
    }
    int amount = Math.max(1, (int) (e.damage() / getConfig().damagePerArmorPoint));
    for (GolemEquipmentSlot slot : ARMOR) {
      if (golem.state().equipment().containsKey(slot)) {
        wear(owner, golem, slot, amount);
      }
    }
  }

  /** The piece loses {@code amount} durability; a piece worn through breaks and is gone. */
  private void wear(PlayerRef owner, GolemHandle golem, GolemEquipmentSlot slot, int amount) {
    String stored = golem.state().equipment().get(slot);
    Optional<ItemRef> taken = stored == null ? Optional.empty() : golem.unequip(slot, stored);
    if (taken.isEmpty()) {
      return;
    }
    ItemRef piece = taken.get();
    if (piece.isUnbreakable() || piece.maxDamage() <= 0) {
      golem.equip(slot, piece);
      return;
    }
    piece.setDamage(piece.damage() + amount);
    if (piece.damage() >= piece.maxDamage()) {
      golem.entity().playEquipmentBreak(slot.slot());
      showPlate(golem);
      return;
    }
    golem.equip(slot, piece);
  }

  private void equipped(PlayerRef owner, GolemHandle golem, ItemRef item) {
    MobRef body = golem.entity();
    cue(body.location().add(0D, body.height() * 0.6D, 0D), new FxCue(CraftingPairCues.GOLEM_ARMORY, FxArgs.builder()
            .text("kind", "equip").id("item", item.type()).flag("fire", false).build()), FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, owner, (FxEmitter fx) -> fx.burst(Particles.itemCrack(item), getConfig().fallbackSparkles, 0.3D)
            .sound(Sounds.ITEM_ARMOR_EQUIP_NETHERITE, 0.8F, 1.0F));
  }

  /** The worn chest piece rides as a plate on the golem's chest, since golem bodies draw no armor of their own. */
  private static void showPlate(GolemHandle golem) {
    LayerPort port = LayerPort.current();
    if (!port.available()) {
      return;
    }
    ItemRef chest = stored(golem, GolemEquipmentSlot.CHESTPLATE);
    if (chest == null) {
      port.hide(golem.entity(), CraftingDeclarations.LAYER_ARMORY_PLATE);
    } else {
      port.show(golem.entity(), LayerSpec.of(CraftingDeclarations.LAYER_ARMORY_PLATE).item(chest));
    }
  }

  private @Nullable GolemEquipmentSlot slotFor(GolemHandle golem, ItemRef held) {
    if (ItemKinds.isMelee(held)) {
      return golem.state().equipment().containsKey(WEAPON) ? null : WEAPON;
    }
    for (GolemEquipmentSlot slot : ARMOR) {
      if (slot.accepts(held) && !golem.state().equipment().containsKey(slot)) {
        return slot;
      }
    }
    return null;
  }

  /** A golem's kill drops as if its weapon had no Looting, so golem farms gain nothing from it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    EntityRef killer = e.causingEntity() == null ? e.directDamager() : e.causingEntity();
    GolemHandle golem = killer == null ? null : GolemancyRuntime.handle(killer).orElse(null);
    ItemRef weapon = golem == null ? null : stored(golem, WEAPON);
    if (weapon != null && ignores(weapon)) {
      e.setLootingLevel(0);
    }
  }

  private boolean ignores(ItemRef weapon) {
    for (String enchantment : getConfig().ignoredEnchantments) {
      if (weapon.enchantmentLevel(Id.parse(enchantment)) > 0) {
        return true;
      }
    }
    return false;
  }

  private static List<GolemEquipmentSlot> armory(GolemHandle golem) {
    List<GolemEquipmentSlot> slots = new ArrayList<>();
    if (golem.state().equipment().containsKey(WEAPON)) {
      slots.add(WEAPON);
    }
    for (GolemEquipmentSlot slot : ARMOR) {
      if (golem.state().equipment().containsKey(slot)) {
        slots.add(slot);
      }
    }
    return slots;
  }

  private static int worn(GolemHandle golem) {
    int count = 0;
    for (GolemEquipmentSlot slot : ARMOR) {
      count += golem.state().equipment().containsKey(slot) ? 1 : 0;
    }
    return count;
  }

  private static boolean isArmor(GolemEquipmentSlot slot) {
    for (GolemEquipmentSlot armor : ARMOR) {
      if (armor == slot) {
        return true;
      }
    }
    return false;
  }

  private static @Nullable ItemRef stored(GolemHandle golem, GolemEquipmentSlot slot) {
    String encoded = golem.state().equipment().get(slot);
    if (encoded == null) {
      return null;
    }
    try {
      return GolemState.decodeItem(encoded);
    } catch (IllegalArgumentException unreadable) {
      return null;
    }
  }

  private record Give(GolemHandle golem, GolemEquipmentSlot slot, ItemRef item) {
  }

  private record Strip(GolemHandle golem) {
  }

  private record Strike(GolemHandle golem, ItemRef weapon, LivingRef victim, EntityDamageByEntityEvent hit) {
  }

  @ConfigDescription("Your iron, copper and frost golems wear a weapon and armor you crafted and fight with their damage, enchantments and protection.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor pieces a golem can wear at levels 1, 2 and 3.", impact = "Higher values let golems wear more armor.")
    int[] armorSlotsByLevel = {1, 2, 4};
    @ConfigDoc(value = "Enchantments a golem's gear never uses: its kills drop as with no Looting, and Mending never repairs it.", impact = "Removing Looting lets armed golems farm more loot.")
    String[] ignoredEnchantments = {"minecraft:looting", "minecraft:mending"};
    @ConfigDoc(value = "Ticks a struck creature burns per Fire Aspect level.", impact = "Higher values make Fire Aspect burn longer.")
    int fireTicksPerLevel = 80;
    @ConfigDoc(value = "Extra push per Knockback level, in blocks per tick.", impact = "Higher values throw struck creatures farther.")
    double knockbackPerLevel = 0.5D;
    @ConfigDoc(value = "Damage a golem takes for each point of durability its armor loses.", impact = "Higher values make armor last longer.")
    double damagePerArmorPoint = 4D;
    @ConfigDoc(value = "Sparkles drawn for players without the Adapt client.", impact = "Higher values draw more sparkles.")
    int fallbackSparkles = 6;
  }
}
