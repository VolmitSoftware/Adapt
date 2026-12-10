/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * While Stealth reports you undetected, a strike on an eligible mob deals your held weapon's own attack damage times a
 * level multiplier, capped, and fixed: no other bonus, Strength or crit scales it, and the victim's armor still applies.
 */
public class StealthAssassinate extends SimpleAdaptation<StealthAssassinate.Config> {
  public static final Id ID = Id.adapt("stealth/assassinate");
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.stealthassassinate.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<Targets> TARGETS = PlayerPreference.of("targets", Targets.class, Targets.ALL, List.of(
          new PlayerPreference.Choice<>(Targets.ALL, Text.key("adapt.stealthassassinate.preferences.preference_targets_all"), Id.minecraft("iron_sword"), 1),
          new PlayerPreference.Choice<>(Targets.HOSTILES, Text.key("adapt.stealthassassinate.preferences.preference_targets_hostiles"), Id.minecraft("zombie_head"), 1),
          new PlayerPreference.Choice<>(Targets.ANIMALS, Text.key("adapt.stealthassassinate.preferences.preference_targets_animals"), Id.minecraft("wheat"), 1))).labelled(Text.key("adapt.stealthassassinate.preferences.preference_targets"));


  private static final Rgb ASSASSINATE_PURPLE = Rgb.of(0x2A0A3A);
  /** Key of the main-hand item's attack damage modifier on the player. */
  private static final Id BASE_ATTACK_DAMAGE = Id.minecraft("base_attack_damage");
  /** The same modifier on 1.20.1, keyed by vanilla's fixed UUID. */
  private static final Id LEGACY_BASE_ATTACK_DAMAGE = Id.minecraft("cb3f55d3-645c-4f38-a497-9c13a33db5cf");

  private final Supplier<StealthCore> stealth;
  private final Cooldowns cooldowns = cooldowns();
  /** Strikes of this tick by victim: the kill rewards wait for the victim's death, which a totem or a later handler can stop. */
  private final Map<UUID, Strike> strikes = new ConcurrentHashMap<>();

  public StealthAssassinate(Supplier<StealthCore> stealth) {
    super(ID);
    this.stealth = Objects.requireNonNull(stealth);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_sword"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_stealth_assassinate_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("wither_rose"))
            .key("challenge_stealth_assassinate_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_stealth_assassinate_50", "stealth.assassinate.executions", 50, 500);
    registerMilestone("challenge_stealth_assassinate_500", "stealth.assassinate.executions", 500, 2000);
  }

  static double computeHealthCap(double base, double factor, double percent) {
    return base + (percent * factor);
  }

  static double computeMultiplier(double base, double factor, double percent) {
    return base + (percent * factor);
  }

  static double computeStrike(double weaponDamage, double multiplier, double maxDamage) {
    return Math.max(0D, Math.min(maxDamage, weaponDamage * multiplier));
  }

  /**
   * The held weapon's own attack damage: the player's base attack damage (1) plus the main-hand item's attack damage
   * modifier. Enchantments, effects and other modifiers are left out.
   */
  static double weaponDamage(PlayerRef player) {
    AttributeMod item = player.modifier(Attributes.ATTACK_DAMAGE, BASE_ATTACK_DAMAGE);
    if (item == null) {
      item = player.modifier(Attributes.ATTACK_DAMAGE, LEGACY_BASE_ATTACK_DAMAGE);
    }
    double bonus = item != null && item.operation() == AttributeOperation.ADD_VALUE ? item.amount() : 0D;
    return player.attributeBase(Attributes.ATTACK_DAMAGE) + bonus;
  }

  static long computeCooldown(double base, double factor, double percent) {
    return Math.max(8000L, Math.round(base - (percent * factor)));
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SNEAK, TARGETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getHealthCap(level), 0), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldown(level), 1), 2);
    statLore(v, Format.f(getMultiplier(level), 1), 3);
    statLore(v, Format.f(getConfig().maxDamage, 0), 4);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null) {
      return;
    }

    PlayerRef attacker = combat.attacker();
    LivingRef target = combat.target();
    Targets selection = preference(attacker, TARGETS);
    if ((preferenceEnabled(attacker, SNEAK) && !attacker.isSneaking())
        || (selection == Targets.HOSTILES && !target.has(EntityTrait.MONSTER))
        || (selection == Targets.ANIMALS && !target.has(EntityTrait.ANIMAL))) {
      return;
    }
    if (!StealthExecution.isExecutable(attacker, target)) {
      return;
    }

    if (!stealth.get().isUndetected(attacker, target)) {
      return;
    }

    double maxHealth = StealthExecution.maxHealth(target);
    if (maxHealth <= 0 || maxHealth > getHealthCap(combat.level())) {
      return;
    }

    UUID id = attacker.uuid();
    long cooldown = getCooldown(combat.level());
    if (!cooldowns.isReady(id, cooldown)) {
      return;
    }

    cooldowns.mark(id, cooldown);
    AbilityDamage.fix(e, computeStrike(weaponDamage(attacker), getMultiplier(combat.level()), getConfig().maxDamage));
    long strikeTick = AdaptApi.clock().tick();
    strikes.values().removeIf((Strike strike) -> strike.tick() != strikeTick);
    strikes.put(target.uuid(), new Strike(id, cooldown, strikeTick));
    xp(attacker, getConfig().xpOnExecution);
    addStat(attacker, "stealth.assassinate.executions", 1);

    Loc center = target.location().add(0, 1.0D, 0);
    cue(center, new FxCue(StealthDeclarations.cue("assassinate"), FxArgs.builder()
        .vector("direction", attacker.eyeLocation().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
        (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 16, 0.35D)
        .particle(Particles.DAMAGE_INDICATOR, 6, 0, 0, 0, 0.25D, 0.05D)
        .burst(Particles.SMOKE, 8, 0.3D)
        .dustBurst(ASSASSINATE_PURPLE, 8, 0.4D, 1.2F)
        .chord(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 1F, 0.6F, Sounds.ITEM_TRIDENT_HIT, 0.5F, 0.7F, Sounds.BLOCK_SCULK_SHRIEKER_SHRIEK, 0.3F, 1.6F));
    if (ScreenPort.current().play(attacker, ScreenFx.pulse(AdaptIds.ScreenEffects.SCREEN_EDGE_TINT, 0.6F, 6)
        .color(StealthFx.SHADE))) {
      return;
    }
    timeline(target.location(), FxKind.AESTHETIC, attacker).duration(5).priority(FxPriority.COMBAT).cullRadius(28)
        .frame((fx, tick, progress) -> {
          fx.ring(Particles.SOUL, 1.4D - (1.1D * progress), 12, 0.2D);
          if (tick == 0) {
            fx.sound(Sounds.ITEM_TRIDENT_RETURN, 0.5F, 0.5F);
          }
        }).start();
  }

  /** A victim that dies in the tick of its strike was killed by it: Knife Work and the masterwork cooldown reset pay out. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Strike strike = strikes.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (strike == null || e.platformCancelled() || killer == null || !killer.uuid().equals(strike.attacker())
        || strike.tick() != AdaptApi.clock().tick()) {
      return;
    }
    KnifeWork.kill(this, killer);
    if (masterworked(killer)) {
      long left = Math.max(0L, getConfig().masterworkKillCooldownMillis);
      if (left == 0L) {
        cooldowns.clear(strike.attacker());
      } else if (left < strike.cooldown()) {
        cooldowns.shorten(strike.attacker(), strike.cooldown(), strike.cooldown() - left);
      }
    }
  }

  private record Strike(UUID attacker, long cooldown, long tick) {
  }

  private double getHealthCap(int level) {
    return computeHealthCap(getConfig().healthCapBase, getConfig().healthCapFactor, getLevelPercent(level));
  }

  public double getMultiplier(int level) {
    return computeMultiplier(getConfig().damageMultiplierBase, getConfig().damageMultiplierFactor, getLevelPercent(level));
  }

  private long getCooldown(int level) {
    return computeCooldown(getConfig().cooldownBase, getConfig().cooldownFactor, getLevelPercent(level));
  }

  @ConfigDescription("While Stealth reports you undetected, a strike on a mob below a max-health cap deals your weapon's damage times a multiplier, up to a cap.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base maximum health a mob can have to be executable.", impact = "Higher values let you execute tougher mobs.")
    double healthCapBase = 22.0;
    @ConfigDoc(value = "Extra executable health granted across levels.", impact = "Higher values raise the executable health cap more per level.")
    double healthCapFactor = 38.0;
    @ConfigDoc(value = "Weapon damage multiplier before level scaling.", impact = "Higher values make every strike hit harder.")
    double damageMultiplierBase = 1.7;
    @ConfigDoc(value = "Weapon damage multiplier added across levels.", impact = "Higher values make higher levels hit harder.")
    double damageMultiplierFactor = 1.2;
    @ConfigDoc(value = "Most damage one strike deals before the victim's armor.", impact = "Higher values let strong weapons hit harder.")
    double maxDamage = 30;
    @ConfigDoc(value = "Base cooldown between executions, in milliseconds.", impact = "Higher values mean longer waits between assassinations.")
    double cooldownBase = 40000;
    @ConfigDoc(value = "How much the cooldown is reduced by leveling, in milliseconds.", impact = "Higher values shorten the cooldown more at higher levels.")
    double cooldownFactor = 20000;
    @ConfigDoc(value = "Experience granted for a successful execution.", impact = "Higher values level the adaptation faster.")
    double xpOnExecution = 45;
    @ConfigDoc(value = "Masterworked: cooldown left after a strike that kills, in milliseconds; 0 resets it fully.", impact = "Higher values slow down chained executions.")
    long masterworkKillCooldownMillis = 0;

    public Config() {
      baseCost = 7;
      costFactor = 0.7;
      maxLevel = 4;
      initialCost = 6;
    }
  }

  public enum Targets { ALL, HOSTILES, ANIMALS }
}
