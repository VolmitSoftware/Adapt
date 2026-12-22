package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Enchanting, second ability: a landed mace smash carries the mace's Fire Aspect, Smite, Bane of
 * Arthropods and Knockback to every other creature in the smash's area, plus bonus damage for each weapon
 * enchantment on the mace. Creatures the smash kills drop as if the mace's Looting had killed them.
 */
public final class SpellSplash extends PairAbility<SpellSplash.Config> {
  static final Id CUE = Id.adapt("kinetics/spell_splash");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final Set<Id> WEAPON = Set.of(EnchantBoost.DENSITY, EnchantBoost.BREACH, Id.minecraft("wind_burst"),
      FIRE_ASPECT, EnchantBoost.SMITE, EnchantBoost.BANE_OF_ARTHROPODS, KNOCKBACK, LOOTING, EnchantBoost.SHARPNESS,
      Id.minecraft("sweeping_edge"));
  private final Map<UUID, Credit> credits = new ConcurrentHashMap<>();

  /** A smash waiting to spread: the mace that struck. */
  private record Smash(ItemRef mace) {
  }

  /** A creature the splash damaged: who gets the kill and the Looting level to roll with. */
  private record Credit(UUID owner, int looting, long until) {
  }

  public SpellSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("enchanted_book"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().perEnchantByLevel, level), 1), 2);
    statLore(v, onOff(true), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), e.target().location(), false, new Smash(e.weapon()));
    }
  }

  /** Spigot posts no smash attempt, so a smash there is read from its mace_smash hit. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AdaptApi.platform().host().family() != PlatformFamily.BUKKIT || !MACE_SMASH.equals(e.damageType())
        || e.damage() <= 0D || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, target, target.location(), false, new Smash(p.inventory().mainHand()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Smash smash = context(Smash.class);
    LivingRef struck = use.target();
    if (smash == null || struck == null || smash.mace() == null || smash.mace().isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    Config c = getConfig();
    int level = use.level();
    ItemRef mace = smash.mace();
    int enchants = Math.min(c.maxEnchantments, (int) mace.enchantments().keySet().stream().filter(WEAPON::contains).count());
    int fireAspect = mace.enchantmentLevel(FIRE_ASPECT);
    int knockback = mace.enchantmentLevel(KNOCKBACK);
    if (enchants <= 0) {
      return Outcome.MISSED;
    }
    double share = byLevel(c.shareByLevel, level);
    double bonus = byLevel(c.perEnchantByLevel, level) * enchants;
    double radius = Math.max(c.baseRadius, KineticsWindburst.smashRadius(p));
    int looting = mace.enchantmentLevel(LOOTING);
    Loc impact = struck.location();
    Map<Id, Integer> levels = Map.of(EnchantBoost.SMITE, mace.enchantmentLevel(EnchantBoost.SMITE),
        EnchantBoost.BANE_OF_ARTHROPODS, mace.enchantmentLevel(EnchantBoost.BANE_OF_ARTHROPODS));
    int hit = 0;
    credits.values().removeIf((Credit credit) -> credit.until() <= AdaptApi.clock().tick());
    for (LivingRef foe : KineticsKit.foes(this, p, impact, radius, c.maxFoes)) {
      if (foe.uuid().equals(struck.uuid()) || !TargetRules.harmable(this, p, foe)) {
        continue;
      }
      boolean player = foe instanceof PlayerRef;
      double scale = player ? c.playerShare : 1D;
      double damage = ((EnchantBoost.damageBonus(levels, foe, null, player) * share) + bonus) * scale;
      int burn = fireAspect > 0 && !foe.fireImmune() ? (int) Math.ceil(fireAspect * c.fireTicksPerLevel * share * scale) : 0;
      Vec3 push = knockback > 0 && (player || TargetRules.movable(p, foe)) ? throwOf(impact, foe, knockback * share * scale)
          : Vec3.ZERO;
      credits.put(foe.uuid(), new Credit(p.uuid(), looting, AdaptApi.clock().tick() + c.creditTicks));
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (!foe.isValid() || foe.isDead()) {
          return;
        }
        if (burn > 0) {
          foe.setFireTicks(Math.max(foe.fireTicks(), burn));
        }
        if (push != Vec3.ZERO) {
          foe.setVelocity(foe.velocity().add(push.x(), push.y(), push.z()));
        }
        AbilityDamage.deal(foe, damage, p);
      });
      hit++;
    }
    if (hit <= 0) {
      return Outcome.MISSED;
    }
    addStat(p, "kinetics.spell_splash.foes", hit);
    cue(impact, new FxCue(CUE, KineticsKit.args(this).number("radius", radius).integer("enchants", enchants).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.ring(Particles.ENCHANT, radius, 32, 0.1D)
            .dustRing(SkillMaterial.ENCHANTING_INK, radius, 24, 0.9F)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 1.3F));
    return Outcome.QUIET;
  }

  private Vec3 throwOf(Loc impact, LivingRef foe, double strength) {
    Vec3 away = foe.location().position().subtract(impact.position()).withY(0D);
    if (away.lengthSquared() < 1.0E-6D) {
      return new Vec3(0D, getConfig().knockbackLift, 0D);
    }
    Vec3 flat = away.normalize().multiply(getConfig().knockbackPerLevel * strength);
    return new Vec3(flat.x(), getConfig().knockbackLift, flat.z());
  }

  /** Creatures the splash killed drop as if the mace's Looting had killed them; farmed creatures drop as they would. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Credit credit = credits.remove(victim.uuid());
    PlayerRef killer = e.killer();
    if (credit == null || credit.until() <= AdaptApi.clock().tick() || killer == null || !killer.uuid().equals(credit.owner())
        || credit.looting() <= 0 || victim instanceof PlayerRef || Mutations.farmed(killer, victim)
        || e.lootingLevel() >= credit.looting()) {
      return;
    }
    e.setLootingLevel(credit.looting());
  }

  @ConfigDescription("A landed mace smash carries the mace's Fire Aspect, Smite, Bane of Arthropods and Knockback to every other creature in its area, adds damage per weapon enchantment, and applies the mace's Looting to the kills.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the mace's Fire Aspect, Smite, Bane of Arthropods and Knockback the area feels at levels 1, 2 and 3.", impact = "Higher values make the splash closer to a direct hit.")
    double[] shareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Bonus damage per weapon enchantment on the mace at levels 1, 2 and 3.", impact = "Higher values make a heavily enchanted mace hit the crowd harder.")
    double[] perEnchantByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Radius of the splash when no Windburst or Comet wave is wider, in blocks.", impact = "Higher values reach more of the crowd.")
    double baseRadius = 3D;
    @ConfigDoc(value = "Most weapon enchantments that add bonus damage.", impact = "Higher values reward stacking enchantments longer.")
    int maxEnchantments = 6;
    @ConfigDoc(value = "Most creatures one smash splashes.", impact = "Higher values cover bigger crowds.")
    int maxFoes = 16;
    @ConfigDoc(value = "Burn ticks per Fire Aspect level at full strength; vanilla gives 80.", impact = "Higher values burn the crowd longer.")
    int fireTicksPerLevel = 80;
    @ConfigDoc(value = "Horizontal speed per Knockback level at full strength, in blocks per tick.", impact = "Higher values throw the crowd farther.")
    double knockbackPerLevel = 0.5D;
    @ConfigDoc(value = "Upward speed of the Knockback throw, in blocks per tick.", impact = "Higher values lift the crowd higher.")
    double knockbackLift = 0.3D;
    @ConfigDoc(value = "Share of the splash players take.", impact = "Higher values make the splash hit players harder.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Ticks a splashed creature stays credited to you for Looting.", impact = "Higher values let slow deaths still drop extra.")
    int creditTicks = 100;
  }
}
