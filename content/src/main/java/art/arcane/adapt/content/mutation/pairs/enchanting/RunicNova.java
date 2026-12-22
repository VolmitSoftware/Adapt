package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading TragOul, first ability: a Plague Nova bursting from a mob you killed carries the weapon that made
 * the kill. Each target takes extra damage from the weapon's damage enchantments, burns from its Fire Aspect, is pushed
 * by its Knockback, and drops Looting extras if the nova kills it. The nova's damage cap rises.
 */
public final class RunicNova extends PairAbility<RunicNova.Config> {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final List<Id> DAMAGE = List.of(EnchantBoost.SHARPNESS, EnchantBoost.SMITE, EnchantBoost.BANE_OF_ARTHROPODS,
      EnchantBoost.IMPALING);
  private static final Id TABLE = Sounds.BLOCK_ENCHANTMENT_TABLE_USE;

  private final Map<UUID, Kill> kills = new ConcurrentHashMap<>();
  private final Map<UUID, Struck> struck = new ConcurrentHashMap<>();
  private Subscription before = () -> {
  };
  private Subscription novas = () -> {
  };

  public RunicNova(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(PlagueNova.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerLevelByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().damageCapByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    before = PlagueNova.beforeBurst((PlayerRef owner, LivingRef corpse) -> remember(owner, corpse));
    novas = PlagueNova.onNova(new PlagueNova.NovaListener() {
      @Override
      public double extraDamage(PlayerRef owner, LivingRef corpse, LivingRef target) {
        return extra(owner, corpse, target);
      }

      @Override
      public void burst(PlayerRef owner, LivingRef corpse, @Nullable ItemRef weapon, List<LivingRef> targets) {
        Kill kill = kills.remove(corpse.uuid());
        if (kill != null && !targets.isEmpty() && getActiveLevel(owner) > 0) {
          fire(owner, null, kill.origin(), false, new Strike(kill, targets));
        }
      }
    });
  }

  @Override
  public void unregister() {
    before.cancel();
    novas.cancel();
    kills.clear();
    struck.clear();
    super.unregister();
  }

  /** Keeps the weapon that made the kill for the nova about to burst, on the corpse's thread. */
  private void remember(PlayerRef owner, LivingRef corpse) {
    if (getActiveLevel(owner) <= 0 || !requirementsMet(owner) || corpse instanceof PlayerRef) {
      return;
    }
    long now = AdaptApi.clock().millis();
    kills.values().removeIf((Kill old) -> now - old.at() > getConfig().memoryMillis);
    ItemRef weapon = owner.inventory().mainHand();
    if (weapon == null || weapon.isEmpty() || weapon.enchantments().isEmpty()) {
      return;
    }
    kills.put(corpse.uuid(), new Kill(Map.copyOf(weapon.enchantments()), corpse.maxHealth(), corpse.location(), now));
  }

  /** The extra damage one nova target takes, held under the raised cap; also marks it for Looting. */
  private double extra(PlayerRef owner, LivingRef corpse, LivingRef target) {
    int level = getActiveLevel(owner);
    Kill kill = kills.get(corpse.uuid());
    if (kill == null || level <= 0 || target instanceof PlayerRef || !canDamageTarget(owner, target)) {
      return 0D;
    }
    int looting = kill.enchants().getOrDefault(LOOTING, 0);
    if (looting > 0) {
      struck.put(target.uuid(), new Struck(owner.uuid(), looting, AdaptApi.clock().millis()));
    }
    double raw = byLevel(getConfig().damagePerLevelByLevel, level) * damageLevels(kill.enchants(), target);
    PlagueNova plague = PairAbility.owned(PlagueNova.ID, PlagueNova.class);
    double base = plague == null ? 0D : Math.min(plague.getConfig().novaMaxDamage,
        plague.getNovaDamage(plague.getActiveLevel(owner), kill.corpseMaxHealth()));
    return Math.max(0D, Math.min(raw, byLevel(getConfig().damageCapByLevel, level) - base));
  }

  /** How many levels of damage enchantments apply to {@code target}: Sharpness always, Smite on undead and the like. */
  static int damageLevels(Map<Id, Integer> enchants, LivingRef target) {
    int total = 0;
    for (Id enchantment : DAMAGE) {
      int levels = enchants.getOrDefault(enchantment, 0);
      if (levels > 0 && EnchantBoost.damageBonus(Map.of(enchantment, levels), target, null, false) > 0D) {
        total += levels;
      }
    }
    return total;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    Struck hit = struck.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (hit == null || killer == null || !killer.uuid().equals(hit.owner())
        || AdaptApi.clock().millis() - hit.at() > getConfig().memoryMillis) {
      return;
    }
    int extra = hit.looting() - killer.inventory().mainHand().enchantmentLevel(LOOTING);
    if (extra > 0) {
      EnchantingPairKit.lootingDrops(this, killer, e.entity(), extra, getConfig().lootingChance, e.drops());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    Kill kill = strike.kill();
    int fire = kill.enchants().getOrDefault(FIRE_ASPECT, 0) * getConfig().fireTicksPerLevel;
    int knock = kill.enchants().getOrDefault(KNOCKBACK, 0);
    Vec3 origin = kill.origin().position();
    List<Loc> hits = new ArrayList<>();
    boolean burning = false;
    for (LivingRef target : strike.targets()) {
      if (target instanceof PlayerRef || !canDamageTarget(owner, target)) {
        continue;
      }
      burning |= fire > 0;
      if (hits.size() < Signature.ACCENT_CAP) {
        hits.add(FxAnchors.contact(target, kill.origin()));
      }
      AdaptApi.scheduler().runEntity(target, () -> {
        if (!target.isValid() || target.isDead()) {
          return;
        }
        if (fire > 0) {
          target.setFireTicks(Math.max(target.fireTicks(), fire));
        }
        if (knock > 0) {
          Vec3 away = target.location().position().subtract(origin).withY(0D);
          Vec3 push = away.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : away.normalize();
          target.setVelocity(target.velocity().add(push.multiply(knock * getConfig().knockPerLevel * getConfig().velocityPerBlock))
              .add(0D, getConfig().knockLift, 0D));
        }
      });
    }
    if (hits.isEmpty()) {
      return Outcome.MISSED;
    }
    cue(owner, kill, hits, burning);
    return Outcome.QUIET;
  }

  private void cue(PlayerRef owner, Kill kill, List<Loc> hits, boolean burning) {
    Loc origin = kill.origin();
    Id rune = strongest(kill.enchants());
    FxArgs.Builder args = FxArgs.builder().integer("hits", hits.size()).flag("burning", burning)
        .color("rune", EnchantingPairKit.runeColor(rune));
    for (int index = 0; index < hits.size(); index++) {
      args.vector("hit" + index, hits.get(index).position().subtract(origin.position()));
    }
    EnchantingCues.play(this, origin, EnchantingDeclarations.CUE_RUNIC_NOVA, args.build(), FxPriority.COMBAT, owner,
        (FxEmitter fx) -> {
          fx.ring(AdaptParticles.BLOOD_MOTE, 1.6D, 16, 0.2D).ring(Particles.ENCHANT, 1D, 10, 0.4D)
              .sound(TABLE, 0.5F, 0.6F);
          for (Loc hit : hits) {
            Vec3 offset = hit.position().subtract(origin.position());
            fx.particle(burning ? Particles.FLAME : Particles.CRIT, 3, offset.x(), offset.y(), offset.z(), 0.15D, 0.05D);
          }
        });
    EnchantingPairKit.packMark(this, origin, owner, PackLook.RUNE_RING_WIDE, SkillMaterial.TRAGOUL_BLOOD, new Vec3(1.6D, 1.6D, 1.6D),
        Quat.IDENTITY, 10);
  }

  /** The damage enchantment with the most levels, for the rune colour; Sharpness when none stands out. */
  private static Id strongest(Map<Id, Integer> enchants) {
    Id best = EnchantBoost.SHARPNESS;
    int most = 0;
    for (Id enchantment : DAMAGE) {
      int levels = enchants.getOrDefault(enchantment, 0);
      if (levels > most) {
        best = enchantment;
        most = levels;
      }
    }
    return best;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    struck.values().removeIf((Struck hit) -> hit.owner().equals(id));
  }

  /** The weapon enchantments of a kill, the corpse's maximum health and where it fell. */
  private record Kill(Map<Id, Integer> enchants, double corpseMaxHealth, Loc origin, long at) {
  }

  /** A nova's struck mobs with the kill that sent it, handed to {@link #run} as the event context. */
  private record Strike(Kill kill, List<LivingRef> targets) {
  }

  /** A nova target of a Looting weapon, so a death inside the window rolls the extra drops. */
  private record Struck(UUID owner, int looting, long at) {
  }

  @ConfigDescription("Plague Novas carry the killing weapon's damage enchantments, Fire Aspect, Knockback and Looting, under a raised damage cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage per level of the weapon's damage enchantment that applies to the target, at levels 1, 2 and 3.", impact = "Higher values make enchanted weapons hit novas harder.")
    double[] damagePerLevelByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most damage one nova deals to one target, base nova and enchantments together, at levels 1, 2 and 3; Plague Nova's own cap is 24.", impact = "Higher values let heavy enchantments cut deeper through crowds.")
    double[] damageCapByLevel = {32D, 36D, 40D};
    @ConfigDoc(value = "Burn time each Fire Aspect level adds to every target, in ticks.", impact = "Higher values burn the pack longer.")
    int fireTicksPerLevel = 80;
    @ConfigDoc(value = "Blocks each Knockback level pushes every target away from the corpse.", impact = "Higher values scatter the pack farther.")
    double knockPerLevel = 2D;
    @ConfigDoc(value = "Velocity that moves a target one block.", impact = "Higher values make every block of knockback throw farther.")
    double velocityPerBlock = 0.4D;
    @ConfigDoc(value = "Upward velocity added to every push.", impact = "Higher values lift pushed targets higher.")
    double knockLift = 0.25D;
    @ConfigDoc(value = "Chance each Looting level adds one extra drop to a nova kill.", impact = "Higher values drop more loot.")
    double lootingChance = 0.33D;
    @ConfigDoc(value = "Milliseconds a kill's weapon and a struck mob stay remembered.", impact = "Higher values keep a slow burst or a late death tied to the weapon.")
    long memoryMillis = 5000L;
  }
}
