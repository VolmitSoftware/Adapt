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

package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
public class BlockingCounterGuard extends SimpleAdaptation<BlockingCounterGuard.Config> {
  public static final Id ID = Id.adapt("blocking/counter_guard");
  private final Map<UUID, Integer> reservedStackCosts = playerState();
  private final BlockingRetaliation retaliation = new BlockingRetaliation(this);

  public BlockingCounterGuard() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_bars"));
    setInterval(1000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_blocking_counter_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_blocking_counter_500", "blocking.counter-guard.damage-reflected", 500, 500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_blocking_counter_max")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  protected void onRuntimeActivated() {
    retaliation.activate();
  }

  @Override
  public void unregister() {
    retaliation.close();
    reservedStackCosts.clear();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BlockingPreferences.PLAYERS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getMaxStacks(level), 1);
    statLore(v, Format.pc(getReflectChance(level), 0), 2);
    statLore(v, Format.f(getReflectDamage(level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (retaliation.consume(e.damager(), e.entity())) {
      return;
    }

    if (!(e.entity() instanceof PlayerRef defender)) {
      return;
    }

    if (!retaliation.accepting() || !hasActiveAdaptation(defender) || !BlockingShields.held(this, defender)) {
      return;
    }

    int level = getActiveLevel(defender);
    int maxStacks = getMaxStacks(level);
    int stacks = getStorageInt(defender, "counterStacks", 0);

    if (defender.isBlocking()) {
      stacks = gainStack(defender, maxStacks, stacks);
    }

    UUID defenderId = defender.uuid();
    int availableStacks = availableStacks(
        stacks,
        reservedStackCosts.getOrDefault(defenderId, 0)
    );
    if (availableStacks <= 0 || !(riposting(defender) || ThreadLocalRandom.current().nextDouble() < getReflectChance(level))) {
      return;
    }

    EntityRef source = e.damager();
    if (source instanceof ProjectileRef projectile && projectile.shooter() != null) {
      source = projectile.shooter();
    }

    if (!(source instanceof LivingRef attacker)
        || (attacker instanceof PlayerRef && !preferenceEnabled(defender, BlockingPreferences.PLAYERS))) {
      return;
    }

    strikeBack(defender, attacker, level, availableStacks, Math.max(0, getConfig().stackCostOnReflect), maxStacks);
  }

  /**
   * Masterwork: a Perfect Guard parry always strikes back and spends every stored stack that no other strike has
   * reserved.
   */
  public void perfectStrike(PlayerRef defender, LivingRef attacker) {
    if (!retaliation.accepting() || !hasActiveAdaptation(defender) || !BlockingShields.held(this, defender)
        || (attacker instanceof PlayerRef && !preferenceEnabled(defender, BlockingPreferences.PLAYERS))) {
      return;
    }
    int level = getActiveLevel(defender);
    int availableStacks = availableStacks(getStorageInt(defender, "counterStacks", 0),
        reservedStackCosts.getOrDefault(defender.uuid(), 0));
    strikeBack(defender, attacker, level, availableStacks, availableStacks, getMaxStacks(level));
  }

  /**
   * Masterwork: adds one stack, as a blocked hit does, for a player who holds Counter Guard.
   */
  public void addStack(PlayerRef defender) {
    if (!hasActiveAdaptation(defender)) {
      return;
    }
    gainStack(defender, getMaxStacks(getActiveLevel(defender)), getStorageInt(defender, "counterStacks", 0));
  }

  private int gainStack(PlayerRef defender, int maxStacks, int stacks) {
    int before = stacks;
    stacks = Math.min(maxStacks, stacks + 1);
    setStorage(defender, "counterStacks", stacks);
    if (stacks != before) {
      boolean nowMaxed = stacks >= maxStacks;
      boolean wasMaxed = getStorageInt(defender, "counterMaxed", 0) == 1;
      displayStacks(defender, stacks, maxStacks);
      stackGainCue(defender, stacks, maxStacks, nowMaxed);
      if (nowMaxed && !wasMaxed) {
        setStorage(defender, "counterMaxed", 1);
        fx(defender.location().add(0, 1.0D, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, defender)
            .sound(Sounds.BLOCK_BEACON_ACTIVATE, 0.3F, 1.8F);
      }
    }
    return stacks;
  }

  private void strikeBack(PlayerRef defender, LivingRef attacker, int level, int availableStacks, int stackCost,
      int maxStacks) {
    UUID defenderId = defender.uuid();
    reserveStackCost(defenderId, stackCost);
    double reflected = getReflectDamage(level) + (availableStacks * getConfig().damagePerStack);
    ReflectionOperation operation = new ReflectionOperation(
        defenderId,
        reflected,
        stackCost,
        availableStacks >= maxStacks,
        maxStacks
    );
    boolean scheduled = retaliation.strike(defender, attacker, reflected,
        () -> releaseStackCost(defenderId, stackCost),
        (Loc attackerLocation) -> completeReflectionOnDefender(defender, attackerLocation, operation));
    if (!scheduled) {
      releaseStackCost(defenderId, stackCost);
    }
  }

  private void stackGainCue(PlayerRef defender, int stacks, int maxStacks, boolean maxed) {
    Loc chest = defender.location().add(0, 1.0D, 0);
    int points = Math.min(8, Math.max(1, stacks));
    if (maxed) {
      cue(chest, new FxCue(BlockingDeclarations.CUE_COUNTER_PIP, FxArgs.builder().vector("direction", defender.eyeLocation().direction()).integer("stacks", stacks).integer("max", maxStacks).flag("maxed", true).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, defender, (FxEmitter fallback) -> {
        GearRigs.stroke(BrushPath.CUT, this, chest, Vec3.UP, 0.2D, 0.7D, GearRigs.WARD, 8, FxKind.FUNCTIONAL, defender, GearRigs.FALLBACK);
        fallback.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.6F);
      });
      return;
    }
    float pitch = (float) (0.8D + (0.6D * ((double) stacks / maxStacks)));
    cue(chest, new FxCue(BlockingDeclarations.CUE_COUNTER_PIP, FxArgs.builder().vector("direction", defender.eyeLocation().direction()).integer("stacks", stacks).integer("max", maxStacks).number("pitch", pitch).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, defender, (FxEmitter fallback) -> {
      GearRigs.stroke(BrushPath.CUT, this, chest, defender.eyeLocation().direction(), 0.2, 0.25 + 0.1 * points, GearRigs.IRON, 10, FxKind.FUNCTIONAL, defender, GearRigs.FALLBACK);
      fallback.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, pitch);
    });
  }

  private void completeReflectionOnDefender(
      PlayerRef defender,
      Loc attackerLocation,
      ReflectionOperation operation
  ) {
    releaseStackCost(operation.defenderId(), operation.stackCost());
    if (!retaliation.accepting() || !defender.isOnline() || defender.isDead()) {
      return;
    }

    int currentStacks = getStorageInt(defender, "counterStacks", 0);
    int newStacks = spentStacks(currentStacks, operation.stackCost());
    setStorage(defender, "counterStacks", newStacks);
    setStorage(defender, "counterMaxed", newStacks >= operation.maxStacks() ? 1 : 0);
    displayStacks(defender, newStacks, operation.maxStacks());
    if (operation.maxed()) {
      grantOnce(defender, "challenge_blocking_counter_max");
    }
    reflectDischarge(this, defender, attackerLocation);
    if (getSkill() instanceof SkillBlocking blocking) {
      blocking.countered(defender);
    }
    xp(defender, operation.reflectedDamage() * getConfig().xpPerReflectedDamage);
    addStat(
        defender,
        "blocking.counter-guard.damage-reflected",
        operation.reflectedDamage()
    );
  }

  private void reserveStackCost(UUID defenderId, int cost) {
    if (cost > 0) {
      reservedStackCosts.merge(defenderId, cost, Integer::sum);
    }
  }

  private void releaseStackCost(UUID defenderId, int cost) {
    if (cost <= 0) {
      return;
    }
    reservedStackCosts.computeIfPresent(defenderId, (unused, reserved) -> {
      int remaining = reserved - cost;
      return remaining > 0 ? remaining : null;
    });
  }

  static int availableStacks(int stacks, int reserved) {
    return Math.max(0, stacks - Math.max(0, reserved));
  }

  static int spentStacks(int currentStacks, int cost) {
    return Math.max(0, currentStacks - Math.max(0, cost));
  }

  static String stackFraction(int stacks, int maxStacks) {
    return Math.max(0, stacks) + "/" + Math.max(1, maxStacks);
  }

  private void displayStacks(PlayerRef defender, int stacks, int maxStacks) {
    GuardFx.pips(defender, stacks, maxStacks);
    if (HudStatus.capable(defender.uuid())) {
      if (stacks > 0) {
        HudStatus.charges(defender.uuid(), this, stacks, maxStacks);
      } else {
        HudStatus.clear(defender.uuid(), this, HudGlyph.CHARGES);
      }
      return;
    }
    String name = TextFormat.GOLD + Text.key("adapt.blocking.counter_guard.name").resolve();
    HudStatus.show(defender, name + TextFormat.GRAY + " " + stackFraction(stacks, maxStacks));
  }

  public static void reflectDischarge(Adaptation<?> owner, PlayerRef defender, Loc attackerLocation) {
    Loc from = defender.eyeLocation();
    Loc to = attackerLocation.add(0, 1.0D, 0);
    FxArgs args = FxArgs.builder().vector("to", to.position()).build();
    GuardFx.cue(owner, from, BlockingDeclarations.CUE_COUNTER, args, FxPriority.COMBAT, defender, (FxEmitter emitter) -> {
      if (from.sameWorld(to)) {
        GearRigs.streak(owner, from, to.position(), GearRigs.STEEL, 0.08D, 6, FxKind.AESTHETIC, defender, GearRigs.FALLBACK);
      } else {
        emitter.burst(Particles.CRIT, 3, 0.2D);
      }
      if (emitter.viewerCount() == 0) {
        return;
      }
      Fx.now(owner, to, FxPriority.COMBAT, FxKind.AESTHETIC, defender)
          .burst(Particles.END_ROD, 6, 0.2D)
          .chord(Sounds.ITEM_TRIDENT_RETURN, 0.7F, 1.3F, Sounds.ENTITY_ARROW_HIT, 0.5F, 0.9F);
    });
  }

  private boolean riposting(PlayerRef defender) {
    return getSkill() instanceof SkillBlocking blocking && blocking.riposting(defender);
  }

  private double getReflectChance(int level) {
    return Math.min(getConfig().maxReflectChance, getConfig().reflectChanceBase + (getLevelPercent(level) * getConfig().reflectChanceFactor));
  }

  private int getMaxStacks(int level) {
    return Math.max(1, (int) Math.round(getConfig().baseStacks + (getLevelPercent(level) * getConfig().stackFactor)));
  }

  private double getReflectDamage(int level) {
    return getConfig().baseReflectDamage + (getLevelPercent(level) * getConfig().reflectDamageFactor);
  }

  private record ReflectionOperation(
      UUID defenderId,
      double reflectedDamage,
      int stackCost,
      boolean maxed,
      int maxStacks
  ) {
  }


  @ConfigDescription("Blocking builds retaliation stacks that reflect damage back to attackers.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Base Stacks for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double baseStacks = 2;
    @ConfigDoc(value = "Controls Stack Factor for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double stackFactor = 8;
    @ConfigDoc(value = "Controls Reflect Chance Base for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reflectChanceBase = 0.08;
    @ConfigDoc(value = "Controls Reflect Chance Factor for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reflectChanceFactor = 0.27;
    @ConfigDoc(value = "Controls Max Reflect Chance for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxReflectChance = 0.6;
    @ConfigDoc(value = "Controls Base Reflect Damage for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double baseReflectDamage = 1;
    @ConfigDoc(value = "Controls Reflect Damage Factor for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reflectDamageFactor = 3.5;
    @ConfigDoc(value = "Controls Damage Per Stack for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damagePerStack = 0.28;
    @ConfigDoc(value = "Controls Stack Cost On Reflect for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int stackCostOnReflect = 1;
    @ConfigDoc(value = "Controls Xp Per Reflected Damage for the Blocking Counter Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerReflectedDamage = 5.0;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
