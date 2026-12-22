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

package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.Mutations;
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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

public class TragoulCorpseExplosion extends SimpleAdaptation<TragoulCorpseExplosion.Config> {
  public static final Id ID = Id.adapt("tragoul/corpse_explosion");
  private static final Rgb NOVA_CRIMSON = new Rgb(150, 12, 12);
  private static final Rgb NOVA_BONE = new Rgb(200, 190, 170);
  private final TragoulNova nova = new TragoulNova(this, new TragoulNova.Settings() {
    @Override
    public boolean ignorePassiveMobs() {
      return getConfig().ignorePassiveMobs;
    }

    @Override
    public long chainSuppressionMillis() {
      return getConfig().chainSuppressionMillis;
    }

    @Override
    public int maxTargets() {
      return getConfig().maxTargets;
    }

    @Override
    public double radius(int level) {
      return getRadius(level);
    }

    @Override
    public double damage(int level, double victimMaxHealth) {
      return getNovaDamage(level, victimMaxHealth);
    }

    @Override
    public int chainDepth(PlayerRef owner) {
      return masterworked(owner) ? Math.max(0, getConfig().masterworkChainDepth) : 0;
    }
  }, (PlayerRef owner, List<LivingRef> hits) -> {
    addStat(owner, "tragoul.corpse-explosion.mobs-detonated", hits.size());
    xp(owner, hits.size() * getConfig().xpPerMobHit);
  });

  public TragoulCorpseExplosion() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("wither_rose"));
    setInterval(25000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_rose"))
        .key("challenge_tragoul_corpse_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherrack"))
            .key("challenge_tragoul_corpse_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_tragoul_corpse_500", "tragoul.corpse-explosion.mobs-detonated", 500, 400);
    registerMilestone("challenge_tragoul_corpse_5k", "tragoul.corpse-explosion.mobs-detonated", 5000, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TragoulPreferences.PASSIVE, TragoulPreferences.TARGETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.tragoul.corpse_explosion.lore1").resolve());
    statLore(v, Format.f(getRadius(level), 1), 2);
    statLore(v, Format.pc(getVictimHealthFraction(level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.entity().killer();
    if (killer == null || GolemKillCredit.isGolemKill(e.entity())) {
      return;
    }
    nova.request(killer, e.entity(), false);
  }

  /**
   * Bursts Corpse Explosion's nova from {@code corpse} as the owner's: its damage for the corpse's maximum health times
   * {@code multiplier}, over {@code radius} blocks, under the target cap and the per-mob chain lockout, never harming
   * blocks. A farmed corpse bursts but grants the owner nothing. Call on the owner's thread.
   */
  public void detonate(PlayerRef owner, LivingRef corpse, double multiplier, double radius) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !(multiplier > 0D) || !Double.isFinite(multiplier)) {
      return;
    }
    double attributeMaxHealth = corpse.attributeValue(Attributes.MAX_HEALTH);
    double maxHealth = Double.isNaN(attributeMaxHealth) ? 20D : attributeMaxHealth;
    nova.requestAt(owner, corpse.location(), radius, getNovaDamage(level, maxHealth) * multiplier, false,
        !Mutations.farmed(owner, corpse));
  }

  /** Bursts the nova at {@code at} for a set {@code damage}, as {@link #detonate} does from a corpse; {@code paid} false grants nothing. */
  public void burstAt(PlayerRef owner, Loc at, double radius, double damage, boolean paid) {
    nova.requestAt(owner, at, radius, damage, false, paid);
  }

  static void detonateServantKill(TragoulCorpseExplosion explosion, PlayerRef owner, LivingRef victim) {
    explosion.nova.request(owner, victim, true);
  }

  public double getRadius(int level) {
    double configured = Math.max(1D, getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor));
    return Math.min(TragoulNova.MAX_RADIUS, configured);
  }

  private double getVictimHealthFraction(int level) {
    return Math.max(0, getConfig().victimHealthFractionBase + (getLevelPercent(level) * getConfig().victimHealthFractionFactor));
  }

  public double getNovaDamage(int level, double victimMaxHealth) {
    double damage = getConfig().baseDamage + (victimMaxHealth * getVictimHealthFraction(level));
    return Math.min(getConfig().maxDamage, damage);
  }

  static void novaFx(Adaptation<?> owner, Loc center, double radius, boolean servant, TragoulNova.Affliction affliction,
                     PlayerRef cause) {
    Rgb tint = servant ? NOVA_BONE : NOVA_CRIMSON;
    boolean plagued = affliction != TragoulNova.Affliction.NONE;
    boolean withered = affliction == TragoulNova.Affliction.WITHER;
    FxArgs args = FxArgs.builder().number("radius", radius).flag("servant", servant).color("tint", tint)
        .flag("plagued", plagued).flag("withered", withered).build();
    Rgb ring = !plagued ? SkillMaterial.TRAGOUL_BLOOD : withered ? TragoulPlagueBearer.PLAGUE_WITHER : TragoulPlagueBearer.PLAGUE_POISON;
    Fx.cue(owner, center, new FxCue(TragOulDeclarations.CUE_NOVA, args), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause,
        (FxEmitter fx) -> fx.ring(Particles.dust(ring, 1.0F), radius, 24, 0.1D)
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("bone_block"))), 8,
                0D, 0.3D, 0D, 0.4D, 0.05D)
            .chord(Sounds.BLOCK_BONE_BLOCK_BREAK, .55F, .65F, Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE, .3F, .85F));
  }

  /** A splinter lodged in {@code enemy}, its tail back toward the corpse at {@code from}. */
  static void novaHitFx(Adaptation<?> owner, LivingRef enemy, Loc from, PlayerRef cause) {
    TragoulCues.play(owner, enemy.location().add(0, 1.0D, 0), TragOulDeclarations.CUE_HIT_FLASH,
        FxArgs.builder().entity("target", enemy.uuid()).color("tint", NOVA_CRIMSON).vector("from", from.position()).build(),
        FxPriority.COMBAT, cause, (FxEmitter fx) -> fx.particle(Particles.DAMAGE_INDICATOR, 2, 0, 0, 0, 0.2D, 0.02D));
  }

  @ConfigDescription("Mobs you kill detonate in a blood nova that damages nearby hostile mobs.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from corpse explosion damage, including servant-triggered explosions.", impact = "When enabled, neutral enemy species remain protected even when provoked.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Base nova radius before level scaling.", impact = "Higher values damage hostile mobs further from the corpse.")
    double radiusBase = 3.0;
    @ConfigDoc(value = "Additional nova radius granted at max level.", impact = "Higher values increase the level-scaled radius growth.")
    double radiusFactor = 3.5;
    @ConfigDoc(value = "Flat nova damage applied to every hostile mob hit.", impact = "Higher values increase the guaranteed damage portion of the nova.")
    double baseDamage = 3.0;
    @ConfigDoc(value = "Fraction of the victim's max health added to nova damage before level scaling.", impact = "Higher values make tanky kills detonate harder.")
    double victimHealthFractionBase = 0.10;
    @ConfigDoc(value = "Additional victim max-health fraction granted at max level.", impact = "Higher values increase the level-scaled damage growth.")
    double victimHealthFractionFactor = 0.40;
    @ConfigDoc(value = "Hard cap on nova damage per mob.", impact = "Prevents extreme bosses from producing one-shot novas.")
    double maxDamage = 24.0;
    @ConfigDoc(value = "Maximum hostile mobs damaged per nova, with a hard runtime ceiling of 16.", impact = "Caps per-kill work to protect server performance.")
    int maxTargets = 12;
    @ConfigDoc(value = "Window in milliseconds during which a nova-damaged mob cannot trigger another nova.", impact = "Prevents chain-reaction detonations.")
    long chainSuppressionMillis = 5000;
    @ConfigDoc(value = "Masterwork: further nova generations a nova-killed corpse can chain through.", impact = "Higher values let novas cascade further through packed groups once Trag Oul is masterworked; 0 keeps chains suppressed.")
    int masterworkChainDepth = 2;
    @ConfigDoc(value = "XP granted per hostile mob hit by a nova.", impact = "Higher values accelerate skill progression from this adaptation.")
    double xpPerMobHit = 6;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
