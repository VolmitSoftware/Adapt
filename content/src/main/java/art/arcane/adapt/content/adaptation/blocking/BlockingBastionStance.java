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
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerVelocityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class BlockingBastionStance extends SimpleAdaptation<BlockingBastionStance.Config> {
  public static final Id ID = Id.adapt("blocking/bastion_stance");
  private static final int BRACED_TILT_TICKS = 10;
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final Id SLATE = Id.minecraft("polished_deepslate");
  private static final double IMPACT_FX_THRESHOLD = 0.4D;
  private static final int HARD_PARRY_TICKS = 4;
  private final Map<UUID, Boolean> activeSessions = playerState();
  private final Map<UUID, BlockingBrace.State> stanceStates = playerState();
  private final BlockingBrace brace = new BlockingBrace(this, stanceStates, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, new BlockingBrace.Stance() {
    @Override
    public boolean holds(PlayerRef p, int level) {
      return level > 0 && (!preferenceEnabled(p, BlockingPreferences.SNEAK_STANCE) || p.isSneaking());
    }

    @Override
    public double amount(PlayerRef p, int level) {
      return BlockingBastionStance.this.holds(p, level) ? braceAmount(getKnockbackReduction(level)) : 0;
    }
  });

  public BlockingBastionStance() {
    super(ID);
    needs(PlatformNeed.partialAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, "no explosion knockback resistance"));
    registerConfiguration(Config.class);
    setIcon(BlockingShields.SHIELD);
    setInterval(2000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_blocking_bastion_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_blocking_bastion_500", "blocking.bastion-stance.projectiles-softened", 500, 500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_blocking_bastion_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    brace.end(player.player());
    if (getActiveLevel(player.player()) > 0) { brace.start(player.player()); }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BlockingPreferences.SNEAK_STANCE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getKnockbackReduction(level), 0), 1);
    statLore(v, Format.pc(getProjectileReduction(level), 0), 2);
    statLore(v, Format.pc(getProjectileNegateChance(level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }

    if (!(e.entity() instanceof PlayerRef defender) || !isBastionStance(defender)) {
      return;
    }

    if (!(e.damager() instanceof ProjectileRef)) {
      return;
    }

    int level = getActiveLevel(defender);
    if (level <= 0) {
      return;
    }

    int sessionCount = getStorageInt(defender, "bastionSessionCount", 0) + 1;
    setStorage(defender, "bastionSessionCount", sessionCount);
    activeSessions.put(defender.uuid(), Boolean.TRUE);
    if (sessionCount >= 10) {
      grantOnce(defender, "challenge_blocking_bastion_10");
    }

    if (ThreadLocalRandom.current().nextDouble() <= getProjectileNegateChance(level)) {
      e.setCancelled(true);
      hardParry(defender);
      xp(defender, getConfig().xpOnNegate);
      addStat(defender, "blocking.bastion-stance.projectiles-softened", 1);
      if (masterworked(defender)) {
        feedCounterGuard(defender);
      }
      return;
    }

    e.setDamage(Math.max(0, e.damage() * (1D - getProjectileReduction(level))));
    softenPuff(defender);
    xp(defender, e.damage() * getConfig().xpPerMitigatedDamage);
    addStat(defender, "blocking.bastion-stance.projectiles-softened", 1);
  }

  private void feedCounterGuard(PlayerRef defender) {
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation instanceof BlockingCounterGuard counter) {
        counter.addStack(defender);
        return;
      }
    }
  }

  private void hardParry(PlayerRef defender) {
    FxAttach brace = Fx.attach(this, defender, new FxCue(BlockingDeclarations.CUE_HARD_PARRY, FxArgs.EMPTY), FxKind.AESTHETIC, defender);
    if (brace.active()) {
      AdaptApi.scheduler().runEntity(defender, brace::end, HARD_PARRY_TICKS);
      return;
    }
    Loc chest = defender.location().add(0, 1.0D, 0);
    fx(chest, FxPriority.COMBAT, FxKind.AESTHETIC, defender)
        .burst(Particles.END_ROD, 2, 0.05D)
        .chord(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 0.9F, Sounds.BLOCK_ANVIL_LAND, 0.3F, 1.6F);
    GearRigs.stroke(BrushPath.CUT, this, chest, Vec3.UP, 1.0D, 0.3D, GearRigs.STEEL, 6, FxKind.AESTHETIC, defender, GearRigs.EVERYONE);
  }

  private void softenPuff(PlayerRef defender) {
    Vec3 level = GuardFx.level(defender);
    Vec3 shield = GuardFx.shieldOffset(defender);
    GuardFx.cue(this, (EntityRef) defender, BlockingDeclarations.CUE_SOFTEN, FxArgs.builder().vector("direction", level).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
            .particle(GuardFx.crack(SLATE), 4, shield.x(), shield.y(), shield.z(), 0.15D, 0.02D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.75F, 0.75F));
    GuardFx.packDrop(this, defender.location().add(shield.x(), shield.y(), shield.z()), defender, PackLook.FRAGMENT,
        SkillMaterial.BLOCKING_SLATE, 2, 0.12D, level, shield.y(), 8);
  }

  /** A braced player's client skips the hurt camera tilt, so the hit reads as taken on the shield. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && holds(p, getActiveLevel(p))) {
      ClientStatePort.current().suppressHurtTilt(p, BRACED_TILT_TICKS);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerVelocityEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (!holds(p, level)) {
      return;
    }

    Vec3 v = e.velocity();
    double horizontal = Math.sqrt((v.x() * v.x()) + (v.z() * v.z()));
    if (braceImpactFx(horizontal, getKnockbackReduction(level))) {
      GuardFx.cue(this, p.location(), BlockingDeclarations.CUE_BASTION, FxArgs.EMPTY, FxPriority.COMBAT, p,
          (FxEmitter fx) -> {
            GearRigs.shock(this, p.location(), 0.25D, 1.0D, GearRigs.ground(p.location(), GearRigs.DUST), 8, FxKind.AESTHETIC, p, GearRigs.FALLBACK);
            fx.sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.4F, 0.9F);
          });
    }
  }

  @Handle
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (e.isSneaking()) {
      if (hasActiveAdaptation(p)) {
        brace.start(p);
      }
      return;
    }

    brace.end(p);
  }

  @Handle
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if ((preferenceEnabled(p, BlockingPreferences.SNEAK_STANCE) && !p.isSneaking()) || brace.active(p)) {
      return;
    }

    if (hasActiveAdaptation(p)) {
      brace.start(p);
    }
  }

  @Handle
  public void on(PlayerGameModeChangeEvent e) {
    GameMode mode = e.newGameMode();
    if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
      brace.end(e.player());
    }
  }

  @Override
  public void unregister() {
    super.unregister();
    brace.clear();
  }

  static double braceAmount(double reduction) {
    return Math.min(1.0D, Math.max(0.0D, reduction));
  }

  static boolean braceImpactFx(double dampedHorizontal, double reduction) {
    if (reduction <= 0) {
      return false;
    }

    double damping = 1.0D - braceAmount(reduction);
    if (damping <= 0) {
      return false;
    }

    return dampedHorizontal / damping > IMPACT_FX_THRESHOLD;
  }

  /** Whether the player holds Bastion Stance now, with the sneak-stance preference and a held shield. */
  public boolean isBastionStance(PlayerRef p) {
    return holds(p, getActiveLevel(p));
  }

  /** Whether the player holds Bastion Stance at {@code level}, with the sneak-stance preference and a held shield. */
  public boolean holds(PlayerRef p, int level) {
    return level > 0 && (p.isBlocking() || ShieldLine.sneakStance(this, p)) && (!preferenceEnabled(p, BlockingPreferences.SNEAK_STANCE) || p.isSneaking())
        && BlockingShields.held(this, p);
  }

  double getKnockbackReduction(int level) {
    return Math.min(getConfig().maxKnockbackReduction, getConfig().knockbackReductionBase + (getLevelPercent(level) * getConfig().knockbackReductionFactor));
  }

  public double getProjectileReduction(int level) {
    return Math.min(getConfig().maxProjectileReduction, getConfig().projectileReductionBase + (getLevelPercent(level) * getConfig().projectileReductionFactor));
  }

  private double getProjectileNegateChance(int level) {
    return Math.min(getConfig().maxProjectileNegateChance, getConfig().projectileNegateChanceBase + (getLevelPercent(level) * getConfig().projectileNegateChanceFactor));
  }

  @Override
  public void onTick() {
    for (UUID playerId : activeSessions.keySet()) {
      PlayerRef p = AdaptApi.platform().host().player(playerId);
      if (p == null || !p.isOnline()) {
        activeSessions.remove(playerId);
        continue;
      }
      withPlayerThread(p, () -> {
        int level = getActiveLevel(p);
        if (level <= 0 || !holds(p, level)) {
          setStorage(p, "bastionSessionCount", 0);
          activeSessions.remove(playerId);
        }
      });
    }
  }

  @ConfigDescription("Sneak-block with a shield to brace against knockback and soften projectiles.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Knockback Reduction Base for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double knockbackReductionBase = 0.18;
    @ConfigDoc(value = "Controls Knockback Reduction Factor for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double knockbackReductionFactor = 0.52;
    @ConfigDoc(value = "Controls Max Knockback Reduction for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxKnockbackReduction = 0.75;
    @ConfigDoc(value = "Controls Projectile Reduction Base for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double projectileReductionBase = 0.12;
    @ConfigDoc(value = "Controls Projectile Reduction Factor for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double projectileReductionFactor = 0.5;
    @ConfigDoc(value = "Controls Max Projectile Reduction for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxProjectileReduction = 0.7;
    @ConfigDoc(value = "Controls Projectile Negate Chance Base for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double projectileNegateChanceBase = 0.05;
    @ConfigDoc(value = "Controls Projectile Negate Chance Factor for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double projectileNegateChanceFactor = 0.22;
    @ConfigDoc(value = "Controls Max Projectile Negate Chance for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxProjectileNegateChance = 0.35;
    @ConfigDoc(value = "Controls Xp Per Mitigated Damage for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerMitigatedDamage = 2.5;
    @ConfigDoc(value = "Controls Xp On Negate for the Blocking Bastion Stance adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnNegate = 8.0;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
