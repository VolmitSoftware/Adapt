package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Brewing, third ability: a harmful splash or lingering potion you throw deals magic damage from
 * the brew's own strength to each creature it doses, plus the damage enchantments of the best weapon on your hotbar
 * that apply to it, and that weapon's Fire Aspect and Looting. A lingering cloud strikes each creature once.
 */
public final class RunedSplash extends PairAbility<RunedSplash.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final int HOTBAR = 9;
  private final Map<UUID, Cloud> clouds = new ConcurrentHashMap<>();
  private final Map<UUID, Struck> struck = new ConcurrentHashMap<>();

  public RunedSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().perEffectLevelByLevel, level), 1);
    statLore(v, getConfig().maxTargets, 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    if (!e.isCancelled() && e.potion().shooter() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0
        && harmfulLevels(Brews.effects(e.item())) > 0) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    int levels = harmfulLevels(Brews.effects(e.item()));
    if (!e.isCancelled() && levels > 0 && e.potion().shooter() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0) {
      long now = AdaptApi.clock().millis();
      clouds.values().removeIf((Cloud cloud) -> now - cloud.since() > getConfig().cloudMemoryMillis);
      clouds.put(e.cloud().uuid(), new Cloud(thrower.uuid(), levels, harmfulTint(Brews.effects(e.item())), now,
          ConcurrentHashMap.newKeySet()));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AreaEffectCloudApplyEvent e) {
    Cloud cloud = e.isCancelled() ? null : clouds.get(e.cloud().uuid());
    PlayerRef thrower = cloud == null ? null : AdaptApi.platform().host().player(cloud.thrower());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      fire(thrower, null, e.cloud().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    Struck hit = struck.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (hit == null || killer == null || !killer.uuid().equals(hit.thrower())
        || AdaptApi.clock().millis() - hit.at() > getConfig().lootWindowMillis) {
      return;
    }
    int extra = hit.looting() - killer.inventory().mainHand().enchantmentLevel(LOOTING);
    if (extra > 0) {
      EnchantingPairKit.lootingDrops(this, killer, e.entity(), extra, getConfig().lootingChance, e.drops());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef thrower = use.player();
    PotionSplashEvent splash = context(PotionSplashEvent.class);
    if (splash != null) {
      Loc at = splash.potion().location();
      List<LivingRef> dosed = new ArrayList<>(splash.affected().keySet());
      dosed.sort(Comparator.comparingDouble((LivingRef living) -> living.location().distanceSquared(at)));
      List<EffectInstance> effects = Brews.effects(splash.item());
      return strike(thrower, use.level(), at, harmfulLevels(effects), harmfulTint(effects), dosed, null);
    }
    AreaEffectCloudApplyEvent round = context(AreaEffectCloudApplyEvent.class);
    Cloud cloud = round == null ? null : clouds.get(round.cloud().uuid());
    return cloud == null ? Outcome.MISSED
        : strike(thrower, use.level(), round.cloud().location(), cloud.levels(), cloud.tint(), round.affected(), cloud.dosed());
  }

  /**
   * Strikes each of {@code dosed} the thrower may harm, nearest first, up to the target cap; with {@code once}, a cloud's
   * record of who it already struck, which also counts toward the cap.
   */
  private Outcome strike(PlayerRef thrower, int level, Loc at, int harmfulLevels, Rgb tint, Collection<LivingRef> dosed,
                         @Nullable Set<UUID> once) {
    double base = byLevel(getConfig().perEffectLevelByLevel, level) * harmfulLevels;
    long now = AdaptApi.clock().millis();
    struck.values().removeIf((Struck old) -> now - old.at() > getConfig().lootWindowMillis);
    List<Loc> hits = new ArrayList<>();
    Id rune = null;
    int count = once == null ? 0 : once.size();
    for (LivingRef target : dosed) {
      if (count >= getConfig().maxTargets) {
        break;
      }
      if (target.uuid().equals(thrower.uuid()) || target.isDead() || !TargetRules.harmable(this, thrower, target)
          || (once != null && !once.add(target.uuid()))) {
        continue;
      }
      count++;
      boolean player = target instanceof PlayerRef;
      ItemRef weapon = bestWeapon(thrower, target);
      double damage = base + (weapon == null ? 0D : EnchantBoost.damageBonus(weapon.enchantments(), target, null, player));
      if (player) {
        damage = Math.min(getConfig().playerCap, damage * getConfig().playerShare);
      }
      int fire = weapon == null || player ? 0 : weapon.enchantmentLevel(FIRE_ASPECT) * getConfig().fireTicksPerLevel;
      int looting = weapon == null ? 0 : weapon.enchantmentLevel(LOOTING);
      if (looting > 0) {
        struck.put(target.uuid(), new Struck(thrower.uuid(), looting, now));
      }
      double dealt = damage;
      AdaptApi.scheduler().runEntity(target, () -> {
        AbilityDamage.dealAs(target, dealt, MAGIC, thrower);
        if (fire > 0) {
          target.setFireTicks(Math.max(target.fireTicks(), fire));
        }
      });
      if (rune == null && weapon != null) {
        rune = strongest(weapon, target);
      }
      if (hits.size() < Signature.ACCENT_CAP) {
        hits.add(FxAnchors.contact(target, at));
      }
    }
    if (hits.isEmpty()) {
      return Outcome.MISSED;
    }
    cue(thrower, at, rune, tint, hits);
    return Outcome.QUIET;
  }

  private void cue(PlayerRef thrower, Loc at, @Nullable Id rune, Rgb tint, List<Loc> hits) {
    FxArgs.Builder args = FxArgs.builder().integer("hits", hits.size()).color("color", tint)
        .color("rune", EnchantingPairKit.runeColor(rune == null ? EnchantBoost.SHARPNESS : rune));
    for (int index = 0; index < hits.size(); index++) {
      args.vector("hit" + index, hits.get(index).position().subtract(at.position()));
    }
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_RUNED_SPLASH, args.build(), FxPriority.COMBAT, thrower,
        (FxEmitter fx) -> {
          fx.ring(Particles.ENCHANT, 1.2D, 12, 0.1D).sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.35F, 1.4F);
          for (Loc hit : hits) {
            Vec3 offset = hit.position().subtract(at.position());
            fx.particle(Particles.CRIT, 4, offset.x(), offset.y(), offset.z(), 0.15D, 0.2D);
          }
        });
  }

  /** The weapon on the thrower's hotbar whose damage enchantments do the most to {@code target}, Fire Aspect breaking ties. */
  private static @Nullable ItemRef bestWeapon(PlayerRef thrower, LivingRef target) {
    ItemRef best = null;
    double bestBonus = -1D;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = thrower.inventory().item(slot);
      if (item == null || item.isEmpty() || !ItemKinds.isMelee(item) || item.enchantments().isEmpty()) {
        continue;
      }
      double bonus = EnchantBoost.damageBonus(item.enchantments(), target, null, target instanceof PlayerRef);
      if (bonus > bestBonus || (bonus == bestBonus && item.enchantmentLevel(FIRE_ASPECT) > best.enchantmentLevel(FIRE_ASPECT))) {
        best = item;
        bestBonus = bonus;
      }
    }
    return best;
  }

  /** The damage enchantment that applies to {@code target} with the highest level on the weapon, for the rune colour. */
  private static @Nullable Id strongest(ItemRef weapon, LivingRef target) {
    Id found = null;
    double most = 0D;
    for (Id enchantment : List.of(EnchantBoost.SHARPNESS, EnchantBoost.SMITE, EnchantBoost.BANE_OF_ARTHROPODS, EnchantBoost.IMPALING)) {
      double part = EnchantBoost.damageBonus(Map.of(enchantment, weapon.enchantmentLevel(enchantment)), target, null, false);
      if (part > most) {
        found = enchantment;
        most = part;
      }
    }
    return found != null ? found : weapon.enchantmentLevel(FIRE_ASPECT) > 0 ? FIRE_ASPECT : null;
  }

  /** The brew's harmful strength: each harmful effect counts its amplifier plus one. */
  static int harmfulLevels(List<EffectInstance> effects) {
    int levels = 0;
    for (EffectInstance effect : effects) {
      if (Brews.harmful(effect.type())) {
        levels += effect.amplifier() + 1;
      }
    }
    return levels;
  }

  /** The colour of the brew's first harmful effect, for the splash it spreads. */
  private static Rgb harmfulTint(List<EffectInstance> effects) {
    for (EffectInstance effect : effects) {
      if (Brews.harmful(effect.type())) {
        return Potions.color(effect.type());
      }
    }
    return Potions.color(MAGIC);
  }

  /** A lingering cloud from one throw: its thrower, the brew's harmful levels and colour, when it formed and who it struck. */
  private record Cloud(UUID thrower, int levels, Rgb tint, long since, Set<UUID> dosed) {
  }

  /** A creature a throw struck with a Looting weapon, so its death within the window rolls the extra drops. */
  private record Struck(UUID thrower, int looting, long at) {
  }

  @ConfigDescription("Your harmful splash and lingering potions deal damage from the brew's strength plus your hotbar weapon's enchantments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Magic damage per harmful effect level in the brew at levels 1, 2 and 3; an effect counts its amplifier plus one.", impact = "Higher values make hostile brews hit harder.")
    double[] perEffectLevelByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks of fire per Fire Aspect level on the weapon.", impact = "Higher values burn struck creatures longer.")
    int fireTicksPerLevel = 60;
    @ConfigDoc(value = "Most creatures one splash or cloud strikes.", impact = "Higher values let one throw strike more creatures.")
    int maxTargets = 12;
    @ConfigDoc(value = "Share of the damage a player takes.", impact = "Higher values make splashes harsher in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Most damage one splash deals to a player.", impact = "Higher values make splashes harsher in PvP.")
    double playerCap = 8D;
    @ConfigDoc(value = "Chance each Looting level of the weapon adds a drop to a creature the splash killed.", impact = "Higher values give more drops.")
    double lootingChance = 0.5D;
    @ConfigDoc(value = "Milliseconds after a strike in which the creature's death still counts for Looting.", impact = "Higher values let later deaths roll Looting.")
    long lootWindowMillis = 1_000L;
    @ConfigDoc(value = "Milliseconds a lingering cloud's struck list is kept.", impact = "Set it to at least the longest cloud you throw.")
    long cloudMemoryMillis = 60_000L;
  }
}
