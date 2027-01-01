package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Brewing leading Enchanting, second ability: while a potion the player brewed runs on them, the enchantments matching
 * its effect on their gear act higher. Every raise is worked out per hit, shot, dig or blow taken and never written to
 * an item, and each brew counts only until its own end tick ({@link Brews#runningBrews}).
 */
public final class BrimmingRunes extends PairAbility<BrimmingRunes.Config> {
  private static final Id MODIFIER = Id.adapt("brewing/brimming_runes");
  private static final Id HASTE = Id.minecraft("haste");
  private static final DataKey<Integer> POWER_LEVELS = DataKey.adapt("brimming_power", DataCodecs.INT);
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final List<Id> MELEE = List.of(EnchantBoost.SHARPNESS, EnchantBoost.SMITE,
      EnchantBoost.BANE_OF_ARTHROPODS, EnchantBoost.IMPALING);
  private static final int HASTE_FALLBACK_TICKS = 20;

  /** A family of enchantments and the brewed effects that raise it. */
  enum Family {
    WEAPON(true, List.of("strength"), List.of(EnchantBoost.SHARPNESS, EnchantBoost.SMITE,
        EnchantBoost.BANE_OF_ARTHROPODS, EnchantBoost.IMPALING, EnchantBoost.POWER)),
    TOOL(true, List.of("haste"), List.of(Id.minecraft("efficiency"))),
    PROTECTION(false, List.of("resistance", "absorption"), List.of(EnchantBoost.PROTECTION)),
    FIRE(false, List.of("fire_resistance"), List.of(EnchantBoost.FIRE_PROTECTION)),
    FALLING(false, List.of("slow_falling"), List.of(EnchantBoost.FEATHER_FALLING));

    private final boolean held;
    private final Set<Id> effects;
    private final List<Id> enchantments;

    Family(boolean held, List<String> effects, List<Id> enchantments) {
      this.held = held;
      Set<Id> ids = new HashSet<>();
      for (String effect : effects) {
        ids.add(Id.minecraft(effect));
      }
      this.effects = Set.copyOf(ids);
      this.enchantments = enchantments;
    }

    boolean raisedBy(Id effect) {
      return effects.contains(effect);
    }
  }

  public BrimmingRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int held = heldBonus(level);
    int worn = Math.min(held, getConfig().armorBonus);
    statLore(v, held == worn ? "+" + held : "+" + held + " / +" + worn, 1);
    statLore(v, Text.key(PairMessages.signatureKey(getSlot()) + (level >= getConfig().familiesAllFromLevel
        ? ".families_all" : ".families_one")).resolve(), 2);
  }

  private int heldBonus(int level) {
    return byLevel(getConfig().bonusByLevel, level);
  }

  private int bonus(Family family, int level) {
    return family.held ? heldBonus(level) : Math.min(heldBonus(level), getConfig().armorBonus);
  }

  /** The families raised right now: every one with a running own brew, or only the first in order below the all level. */
  Set<Family> families(PlayerRef player, int level) {
    Set<Family> running = EnumSet.noneOf(Family.class);
    for (EffectInstance effect : Brews.runningBrews(player)) {
      for (Family family : Family.values()) {
        if (family.raisedBy(effect.type())) {
          running.add(family);
        }
      }
    }
    if (running.isEmpty() || level >= getConfig().familiesAllFromLevel) {
      return running;
    }
    for (String name : getConfig().familyOrder) {
      for (Family family : running) {
        if (family.name().equalsIgnoreCase(name)) {
          return EnumSet.of(family);
        }
      }
    }
    return EnumSet.of(running.iterator().next());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.damage() <= 0D || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef) {
      return;
    }
    if (e.damager() instanceof ProjectileRef arrow) {
      Integer extra = arrow.data().get(POWER_LEVELS);
      if (extra != null && extra > 0) {
        e.setDamage(e.damage() + EnchantBoost.damageBonus(Map.of(EnchantBoost.POWER, extra), target, arrow, false));
      }
      return;
    }
    if (!(e.damager() instanceof PlayerRef player) || target.uuid().equals(player.uuid())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !families(player, level).contains(Family.WEAPON)) {
      return;
    }
    ItemRef weapon = player.inventory().mainHand();
    Map<Id, Integer> own = new HashMap<>();
    Map<Id, Integer> raised = new HashMap<>();
    for (Id enchantment : MELEE) {
      int mine = weapon == null || weapon.isEmpty() ? 0 : weapon.enchantmentLevel(enchantment);
      if (mine > 0) {
        own.put(enchantment, mine);
        raised.put(enchantment, EnchantBoost.virtualLevel(weapon, enchantment, bonus(Family.WEAPON, level),
            getConfig().highestLevel));
      }
    }
    double extra = EnchantBoost.damageBonus(raised, target, null, false) - EnchantBoost.damageBonus(own, target, null, false);
    if (extra > 1.0E-9D) {
      e.setDamage(e.damage() + extra);
    }
  }

  /** Power is read from the bow when the arrow leaves and carried on the arrow, so the bonus is the shot's, not the hit's. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)) {
      return;
    }
    int level = getActiveLevel(player);
    int own = e.bow().enchantmentLevel(EnchantBoost.POWER);
    if (level <= 0 || own <= 0 || !families(player, level).contains(Family.WEAPON)) {
      return;
    }
    int extra = EnchantBoost.virtualLevel(e.bow(), EnchantBoost.POWER, bonus(Family.WEAPON, level),
        getConfig().highestLevel) - own;
    if (extra > 0) {
      arrow.data().set(POWER_LEVELS, extra);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.ignoreReductions() || e.damage() <= 0D || !(e.entity() instanceof PlayerRef wearer)) {
      return;
    }
    int level = getActiveLevel(wearer);
    if (level <= 0) {
      return;
    }
    Map<Id, Integer> extra = new HashMap<>();
    for (Family family : families(wearer, level)) {
      if (family.held) {
        continue;
      }
      for (EquipmentSlot slot : ARMOR) {
        ItemRef piece = wearer.equipment(slot);
        for (Id enchantment : family.enchantments) {
          int own = piece == null || piece.isEmpty() ? 0 : piece.enchantmentLevel(enchantment);
          if (own > 0) {
            int gain = EnchantBoost.virtualLevel(piece, enchantment, bonus(family, level), getConfig().highestLevel) - own;
            extra.merge(enchantment, gain, Integer::sum);
          }
        }
      }
    }
    if (extra.isEmpty()) {
      return;
    }
    double scale = EnchantBoost.protectionScale(wearer, extra, e, getConfig().protectionPointCap);
    if (scale < 1D) {
      e.setDamage(e.damage() * scale);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    ItemRef tool = e.item();
    int own = tool == null || tool.isEmpty() ? 0 : tool.enchantmentLevel(Family.TOOL.enchantments.getFirst());
    if (level <= 0 || own <= 0 || !families(player, level).contains(Family.TOOL)) {
      clearEfficiency(player);
      return;
    }
    int raised = EnchantBoost.virtualLevel(tool, Family.TOOL.enchantments.getFirst(), bonus(Family.TOOL, level),
        getConfig().highestLevel);
    if (raised <= own) {
      clearEfficiency(player);
      return;
    }
    if (player.hasAttribute(Attributes.MINING_EFFICIENCY)) {
      player.setTransientModifier(Attributes.MINING_EFFICIENCY,
          new AttributeMod(MODIFIER, (double) raised * raised - (double) own * own, AttributeOperation.ADD_VALUE));
    } else {
      EffectInstance haste = player.effect(HASTE);
      int amplifier = (haste == null ? 0 : haste.amplifier()) + raised - own;
      player.addEffect(EffectInstance.of(HASTE, HASTE_FALLBACK_TICKS, amplifier).withParticles(false));
    }
  }

  private void clearEfficiency(PlayerRef player) {
    player.removeModifier(Attributes.MINING_EFFICIENCY, MODIFIER);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    clearEfficiency(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    clearEfficiency(e.player());
  }

  /** Drinking an own brew that raises a family the player's gear carries glints the raised gear once. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !Brews.brewedBy(e.item(), player)) {
      return;
    }
    List<Family> raised = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.item())) {
      for (Family family : Family.values()) {
        if (family.raisedBy(effect.type()) && !raised.contains(family) && carries(player, family)) {
          raised.add(family);
        }
      }
    }
    if (!raised.isEmpty()) {
      fire(player, null, player.location(), false, new Drink(raised));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Drink drink = context(Drink.class);
    if (drink == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    boolean held = drink.families().stream().anyMatch((Family family) -> family.held);
    Loc at = held ? FxAnchors.hand(player, Hand.MAIN_HAND) : player.location().add(0D, FxAnchors.CONTACT_HEIGHT, 0D);
    FxArgs args = FxArgs.builder().text("slot", held ? "hand" : "armor").integer("families", drink.families().size())
        .build();
    cue(at, new FxCue(BrewingDeclarations.Cues.BRIMMING_RUNES, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.ENCHANT, getConfig().fallbackGlyphs, 0D, 0D, 0D, 0.25D, 0.4D)
            .sound(Id.minecraft("block.enchantment_table.use"), 0.3F, 1.4F));
    return Outcome.QUIET;
  }

  /** True when the gear the family reads carries one of its enchantments. */
  private static boolean carries(PlayerRef player, Family family) {
    List<ItemRef> gear = new ArrayList<>();
    if (family.held) {
      gear.add(player.inventory().mainHand());
    } else {
      for (EquipmentSlot slot : ARMOR) {
        gear.add(player.equipment(slot));
      }
    }
    for (ItemRef item : gear) {
      for (Id enchantment : family.enchantments) {
        if (item != null && !item.isEmpty() && item.enchantmentLevel(enchantment) > 0) {
          return true;
        }
      }
    }
    return false;
  }

  private record Drink(List<Family> families) {
  }

  @ConfigDescription("While a potion you brewed runs on you, the enchantments matching its effect on your gear act higher.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra levels for weapon and tool enchantments at levels 1, 2 and 3.", impact = "Higher values hit and dig harder under your brews.")
    int[] bonusByLevel = {1, 1, 2};
    @ConfigDoc(value = "Most extra levels an armor enchantment gains.", impact = "Higher values cut more damage under your brews.")
    int armorBonus = 1;
    @ConfigDoc(value = "Mutation level from which every matching family is raised at once; below it only the first in the family order.", impact = "Lower values raise every family sooner.")
    int familiesAllFromLevel = 2;
    @ConfigDoc(value = "Which family is raised when only one is: the first in this list with a running brew. Names: weapon, tool, protection, fire, falling.", impact = "Reordering picks a different family at level 1.")
    List<String> familyOrder = List.of("weapon", "tool", "protection", "fire", "falling");
    @ConfigDoc(value = "Highest level a raised enchantment acts at.", impact = "Higher values let already high enchantments climb further.")
    int highestLevel = 10;
    @ConfigDoc(value = "Most protection points the raise may add; the vanilla total of 20 still caps every blow.", impact = "Lower values keep worn sets further from the cap.")
    int protectionPointCap = 20;
    @ConfigDoc(value = "Enchant glyph particles a plain client sees when a raised brew is drunk.", impact = "Higher values draw a thicker glint.")
    int fallbackGlyphs = 8;
  }
}
