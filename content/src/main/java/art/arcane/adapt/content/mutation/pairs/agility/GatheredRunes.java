package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Enchanting, second ability: holding Slipstream's top speed gathers the held weapon's runes, and the
 * next melee hit releases them as extra damage for every enchantment level on the weapon, with Fire Aspect, Knockback,
 * Sweeping Edge and Smite or Bane counted two levels higher for that hit.
 */
public final class GatheredRunes extends PairAbility<GatheredRunes.Config> {
  private static final Id CUE_GATHER = Id.adapt("agility/gathered_runes");
  private static final Id CUE_RELEASE = Id.adapt("agility/gathered_release");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id SWEEPING_EDGE = Id.minecraft("sweeping_edge");
  private static final List<Id> UNDEAD_AND_ARTHROPOD = List.of(EnchantBoost.SMITE, EnchantBoost.BANE_OF_ARTHROPODS);
  private static final Set<Id> CURSES = Set.of(Id.minecraft("binding_curse"), Id.minecraft("vanishing_curse"));
  private final Map<UUID, Charge> charges = playerState();

  public GatheredRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_sword"));
    requires(Slipstream.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().chargeTicksByLevel, level) * 50L, 1), 1);
    statLore(v, "+" + Format.f(byLevel(getConfig().perLevelByLevel, level), 2), 2);
    statLore(v, "+" + Format.f(byLevel(getConfig().capByLevel, level), 0), 3);
    statLore(v, "+" + getConfig().virtualBoost, 4);
  }

  @Override
  public void unregister() {
    for (Charge charge : charges.values()) {
      charge.glyphs.end();
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Charge charge = charges.get(player.uuid());
    if (charge == null && !player.isSprinting()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      drain(player);
      return;
    }
    long now = AgilityMoves.now();
    if (charge == null) {
      if (AgilityMoves.atTopSpeed(player)) {
        begin(player, level, now);
      }
      return;
    }
    if (!charge.charged) {
      if (!AgilityMoves.atTopSpeed(player)) {
        drain(player);
      } else if (now - charge.since >= byLevel(getConfig().chargeTicksByLevel, level)) {
        charge.charged = true;
        charge.sprintedAt = now;
        charge.glyphs.update(AgilityMoves.args(this).integer("build", 0).flag("charged", true).build());
        if (!charge.glyphs.active()) {
          plainGather(player);
        }
      }
      return;
    }
    if (player.isSprinting()) {
      charge.sprintedAt = now;
    } else if (now - charge.sprintedAt > getConfig().fadeTicks) {
      drain(player);
    } else {
      long left = getConfig().fadeTicks - (now - charge.sprintedAt) + 1L;
      AdaptApi.scheduler().runEntity(player, () -> fade(player, charge), Math.max(1L, left));
    }
  }

  /** The runes start gathering as the run reaches top speed. */
  private void begin(PlayerRef player, int level, long now) {
    int build = byLevel(getConfig().chargeTicksByLevel, level);
    FxAttach glyphs = Fx.attach(this, player,
        new FxCue(CUE_GATHER, AgilityMoves.args(this).integer("build", build).flag("charged", false).build()),
        FxKind.AESTHETIC, player);
    charges.put(player.uuid(), new Charge(now, glyphs));
  }

  private void fade(PlayerRef player, Charge charge) {
    if (charges.get(player.uuid()) == charge && charge.charged && !player.isSprinting()
        && AgilityMoves.now() - charge.sprintedAt > getConfig().fadeTicks) {
      drain(player);
    }
  }

  private void drain(PlayerRef player) {
    Charge charge = charges.remove(player.uuid());
    if (charge != null) {
      charge.glyphs.end();
    }
  }

  /** Whether the player's runes are gathered and still held: sprinting, or stopped for less than the fade time. */
  boolean charged(PlayerRef player) {
    Charge charge = charges.get(player.uuid());
    return charge != null && charge.charged
        && (player.isSprinting() || AgilityMoves.now() - charge.sprintedAt <= getConfig().fadeTicks);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.fixed(e) || AbilityDamage.dealing()
        || getActiveLevel(player) <= 0) {
      return;
    }
    Charge held = charges.get(player.uuid());
    if (held == null || !held.charged) {
      return;
    }
    if (!charged(player)) {
      drain(player);
      return;
    }
    if (enchantmentLevels(player.inventory().mainHand()) <= 0 || !TargetRules.harmable(this, player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    ItemRef weapon = player.inventory().mainHand();
    int levels = enchantmentLevels(weapon);
    if (levels <= 0) {
      return Outcome.MISSED;
    }
    drain(player);
    boolean pvp = target instanceof PlayerRef;
    double base = e.damage();
    double bonus = bonus(levels, use.level(), pvp);
    Map<Id, Integer> raised = raised(weapon, pvp ? EnchantBoost.PLAYER_EXTRA_CAP : getConfig().virtualBoost);
    double slaying = EnchantBoost.damageBonus(only(raised, UNDEAD_AND_ARTHROPOD), target, null, pvp)
        - EnchantBoost.damageBonus(only(weapon.enchantments(), UNDEAD_AND_ARTHROPOD), target, null, pvp);
    e.setDamage(base + bonus + Math.max(0D, slaying));
    int fire = raised.getOrDefault(FIRE_ASPECT, 0);
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * getConfig().fireTicksPerLevel));
    }
    int knock = raised.getOrDefault(KNOCKBACK, 0) - weapon.enchantmentLevel(KNOCKBACK);
    Vec3 away = target.location().position().subtract(player.location().position()).withY(0D);
    if (knock > 0 && away.lengthSquared() > 1.0E-6D) {
      target.setVelocity(target.velocity().add(away.normalize().multiply(getConfig().knockbackPerLevel * knock)));
    }
    int sweep = raised.getOrDefault(SWEEPING_EDGE, 0);
    if (sweep > weapon.enchantmentLevel(SWEEPING_EDGE)) {
      sweep(player, target, base * sweep / (sweep + 1D));
    }
    release(player, target, levels);
    return Outcome.QUIET;
  }

  /** The flat bonus: per enchantment level, held at the cap, and shared down against a player. */
  double bonus(int levels, int level, boolean pvp) {
    double bonus = Math.min(byLevel(getConfig().capByLevel, level), levels * byLevel(getConfig().perLevelByLevel, level));
    return pvp ? bonus * getConfig().pvpShare : bonus;
  }

  /** Every enchantment level on the item, curses left out. */
  static int enchantmentLevels(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return 0;
    }
    int levels = 0;
    for (Map.Entry<Id, Integer> enchantment : item.enchantments().entrySet()) {
      if (!CURSES.contains(enchantment.getKey())) {
        levels += Math.max(0, enchantment.getValue());
      }
    }
    return levels;
  }

  /** Fire Aspect, Knockback, Sweeping Edge, Smite and Bane raised by {@code delta} for one hit; the item is untouched. */
  private Map<Id, Integer> raised(ItemRef weapon, int delta) {
    Map<Id, Integer> levels = new HashMap<>();
    for (Id enchantment : List.of(FIRE_ASPECT, KNOCKBACK, SWEEPING_EDGE, EnchantBoost.SMITE,
        EnchantBoost.BANE_OF_ARTHROPODS)) {
      int level = EnchantBoost.virtualLevel(weapon, enchantment, delta, getConfig().virtualCap);
      if (level > 0) {
        levels.put(enchantment, level);
      }
    }
    return levels;
  }

  private static Map<Id, Integer> only(Map<Id, Integer> levels, List<Id> kept) {
    Map<Id, Integer> picked = new HashMap<>();
    for (Id id : kept) {
      Integer level = levels.get(id);
      if (level != null && level > 0) {
        picked.put(id, level);
      }
    }
    return picked;
  }

  /** The raised Sweeping Edge's sweep on creatures beside the target, a hit a sprint swing never sweeps on its own. */
  private void sweep(PlayerRef player, LivingRef target, double damage) {
    double reach = getConfig().sweepReach;
    for (EntityRef near : target.nearbyEntities(reach, getConfig().sweepHeight, reach)) {
      if (near instanceof LivingRef other && other != target && !other.uuid().equals(player.uuid())
          && !(other instanceof PlayerRef) && TargetRules.harmable(this, player, other)) {
        AbilityDamage.deal(other, getConfig().sweepFlat + damage, player);
      }
    }
  }

  private void release(PlayerRef player, LivingRef target, int levels) {
    Loc hit = FxAnchors.contact(target, player.location());
    Vec3 swing = target.location().position().subtract(player.location().position()).withY(0D);
    FxCue cue = new FxCue(CUE_RELEASE, AgilityMoves.args(this).integer("levels", levels)
        .vector("direction", swing.lengthSquared() <= 1.0E-6D ? player.location().direction().withY(0D) : swing.normalize())
        .build());
    cue(hit, cue, FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .ring(Particles.ENCHANT, getConfig().fallbackRingRadius, getConfig().fallbackRingPoints, 0D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.1F));
  }

  /** Where no client plays the attached glyphs, a few enchant glyphs flash at the weapon hand as the charge completes. */
  private void plainGather(PlayerRef player) {
    FxCue cue = new FxCue(CUE_GATHER, AgilityMoves.args(this).integer("build", 0).flag("charged", true).build());
    cue(FxAnchors.hand(player, Hand.MAIN_HAND), cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, getConfig().fallbackRingPoints, 0D, 0D, 0D, 0.2D, 0.3D)
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.4F, 1.4F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drain(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    drain(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    drain(e.player());
  }

  private static final class Charge {
    private final long since;
    private final FxAttach glyphs;
    private boolean charged;
    private long sprintedAt;

    private Charge(long since, FxAttach glyphs) {
      this.since = since;
      this.glyphs = glyphs;
    }
  }

  @ConfigDescription("Holding top speed gathers your weapon's runes; the next hit adds damage for every enchantment level on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks at Slipstream's top speed that gather the runes at levels 1, 2 and 3.", impact = "Lower values charge the opening hit sooner.")
    int[] chargeTicksByLevel = {60, 50, 40};
    @ConfigDoc(value = "Extra damage per enchantment level on the weapon at levels 1, 2 and 3.", impact = "Higher values hit harder with rich blades.")
    double[] perLevelByLevel = {0.5D, 0.75D, 1.0D};
    @ConfigDoc(value = "Most extra damage one released hit adds at levels 1, 2 and 3.", impact = "Higher values let heavily enchanted weapons hit harder.")
    double[] capByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Levels Fire Aspect, Knockback, Sweeping Edge, Smite and Bane of Arthropods count higher for the released hit.", impact = "Higher values strengthen those enchantments more.")
    int virtualBoost = 2;
    @ConfigDoc(value = "Highest level a raised enchantment may count at.", impact = "Higher values let the boost go further past the normal caps.")
    int virtualCap = 10;
    @ConfigDoc(value = "Share of the extra damage that holds against players.", impact = "Higher values hit players harder.")
    double pvpShare = 0.5D;
    @ConfigDoc(value = "Ticks the gathered runes hold after you stop sprinting.", impact = "Higher values keep the charge longer after a stop.")
    long fadeTicks = 20L;
    @ConfigDoc(value = "Burn ticks per raised Fire Aspect level.", impact = "Higher values set targets burning longer.")
    int fireTicksPerLevel = 80;
    @ConfigDoc(value = "Knockback speed per raised Knockback level, in blocks per tick.", impact = "Higher values throw targets farther.")
    double knockbackPerLevel = 0.5D;
    @ConfigDoc(value = "Blocks around the target the raised sweep reaches, sideways.", impact = "Higher values sweep a wider ring.")
    double sweepReach = 1D;
    @ConfigDoc(value = "Blocks around the target the raised sweep reaches, up and down.", impact = "Higher values sweep taller creatures.")
    double sweepHeight = 0.25D;
    @ConfigDoc(value = "Flat damage every swept creature takes before the Sweeping Edge share.", impact = "Higher values make the sweep hurt more.")
    double sweepFlat = 1D;
    @ConfigDoc(value = "Radius of the glyph ring on plain clients, in blocks.", impact = "Higher values draw a wider ring.")
    double fallbackRingRadius = 0.6D;
    @ConfigDoc(value = "Glyphs in the plain release ring and charge flash.", impact = "Higher values draw more glyphs.")
    int fallbackRingPoints = 10;
  }
}
