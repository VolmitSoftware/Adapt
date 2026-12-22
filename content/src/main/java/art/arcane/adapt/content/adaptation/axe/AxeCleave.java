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

package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class AxeCleave extends SimpleAdaptation<AxeCleave.Config> {
  private static final Id STRIPPED_OAK_LOG = Id.minecraft("stripped_oak_log");
  /** A bark splinter's size: two sixteenths by one by four. */
  private static final Vec3 SPLINTER = new Vec3(0.125D, 0.0625D, 0.25D);
  public static final Id ID = Id.adapt("axe/cleave");
  private static final Map<Id, ShareRule> SHARE_RULES = new ConcurrentHashMap<>();
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> getConfig().ignorePassiveMobs);

  public AxeCleave() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("diamond_axe"));
    setInterval(9973);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("diamond_axe"))
        .key("challenge_axe_cleave_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_axe"))
            .key("challenge_axe_cleave_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_axe_cleave_1k", "axe.cleave.targets-hit", 1000, 500);
    registerMilestone("challenge_axe_cleave_10k", "axe.cleave.targets-hit", 10000, 1800);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.IGNORE_PASSIVE, AxePreferences.PLAYERS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.RED, "+ ", (int) Math.round(getHalfArcDegrees(level) * 2D) + "°", 1);
    statLore(v, TextFormat.RED, "x ", getTargetCap(level), 2);
    statLore(v, TextFormat.RED, "+ ", Format.pc(getDamageShare(level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    long now = System.currentTimeMillis();
    if (arc.isCleaving(e.entity().uuid(), now)) {
      return;
    }

    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null) {
      return;
    }

    double baseDamage = e.damage();
    if (baseDamage <= 0D) {
      return;
    }

    PlayerRef p = combat.attacker();
    LivingRef primary = combat.target();
    int level = combat.level();
    double secondary = baseDamage * getDamageShare(level);
    if (secondary <= 0D) {
      return;
    }

    double halfArc = getSkill() instanceof SkillAxes axes && axes.heavyBlow(p, primary)
        ? axes.heavyArc(getHalfArcDegrees(level)) : getHalfArcDegrees(level);
    for (ShareRule rule : SHARE_RULES.values()) {
      halfArc = Math.min(180D, halfArc + Math.max(0D, rule.arcWiden(p)));
    }
    List<LivingRef> targets = arc.targets(p, primary, getRadius(level), halfArc, getTargetCap(level),
        preferenceEnabled(p, AxePreferences.PLAYERS),
        getConfig().ignorePassiveMobs || preferenceEnabled(p, AxePreferences.IGNORE_PASSIVE));
    AxeSunder sunder = masterworked(p) ? AxeSunder.of(getSkill()) : null;
    for (LivingRef target : targets) {
      double share = getDamageShare(level);
      for (ShareRule rule : SHARE_RULES.values()) {
        share = rule.share(p, target, share);
      }
      arc.strike(target, p, baseDamage * share, now, (LivingRef struck) -> {
        cue(struck.location().add(0D, struck.height() * 0.6D, 0D), new FxCue(AxesDeclarations.CUE_CLEAVE_CUT,
                FxArgs.builder().vector("direction", p.eyeLocation().direction()).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, p,
            (FxEmitter fallback) -> fallback
                .burst(Particles.CRIT, 5, 0.25D));
        if (sunder != null) {
          sunder.shred(p, struck);
        }
      });
    }

    if (!targets.isEmpty()) {
      int total = targets.size();
      AdaptApi.scheduler().runEntity(p, () -> {
        damageHand(p, getConfig().durabilityCost);
        addStat(p, "axe.cleave.targets-hit", total);
        xp(p, total * getConfig().xpPerTarget);
      });
      Loc feet = p.location();
      Vec3 look = p.eyeLocation().direction();
      boolean left = p.leftHanded();
      double reach = AxeCleaveArc.reach(feet, primary, targets);
      double arcHalf = halfArc;
      int splinters = Math.min(4, 1 + total);
      cue(feet, AxeCleaveArc.cue(AxesDeclarations.CUE_CLEAVE, look, left, reach, arcHalf, total),
          FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
            AxeCleaveArc.fallbackArc(fallback, Particles.CRIT, look, reach, arcHalf, 8);
            fallback.chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 1.0F, 0.8F, Sounds.ITEM_AXE_STRIP, 0.35F, 1.2F);
            Vec3 head = AxeCleaveArc.head(look, left, arcHalf);
            Loc at = feet.add(head.multiply(reach)).add(0D, AxeCleaveArc.WAIST, 0D);
            AxeShards.blocks(this, p, at, head, STRIPPED_OAK_LOG, splinters, SPLINTER, 0.8D, AxeCleaveArc.WAIST, 16);
            AxeShards.pack(this, p, at, head, PackLook.SHARD, SkillMaterial.AXES_BARK, splinters, SPLINTER, 0.8D,
                AxeCleaveArc.WAIST, 4, 6);
          });
    }
  }

  /**
   * Lets {@code source} change Cleave's damage share for each arc target, given the share so far, and widen its half
   * arc, capped at a full turn. Registering again under {@code source} replaces the earlier rule.
   */
  public static void contributeShare(Id source, ShareRule rule) {
    SHARE_RULES.put(source, rule);
  }

  /** A contribution to Cleave's per-target damage share and arc width. */
  public interface ShareRule {
    double share(PlayerRef p, LivingRef target, double base);

    default double arcWiden(PlayerRef p) {
      return 0D;
    }
  }

  @Override
  public void onTick() {
    arc.prune(System.currentTimeMillis());
  }

  public double getHalfArcDegrees(int level) {
    return getConfig().halfArcDegreesBase + (getLevelPercent(level) * getConfig().halfArcDegreesFactor);
  }

  public double getRadius(int level) {
    return getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor);
  }

  public int getTargetCap(int level) {
    return getConfig().targetCapBase + (int) Math.floor(getLevelPercent(level) * getConfig().targetCapMaxBonus);
  }

  public double getDamageShare(int level) {
    return getConfig().damageShareBase + (getLevelPercent(level) * getConfig().damageShareFactor);
  }

  @Override
  public void unregister() {
    arc.clear();
    super.unregister();
  }

  @ConfigDescription("Melee axe swings cleave extra enemies in a short frontal arc.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from area damage and its secondary effects.", impact = "When enabled, protected mobs do not consume target limits. Direct attacks and player targeting are unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Half the cleave arc width in degrees before level scaling.", impact = "Higher values widen the frontal cone that cleave can hit.")
    double halfArcDegreesBase = 25;
    @ConfigDoc(value = "Extra half-arc degrees granted by leveling.", impact = "Higher values widen the cleave cone faster with level.")
    double halfArcDegreesFactor = 25;
    @ConfigDoc(value = "Cleave reach in blocks before level scaling.", impact = "Higher values let cleave strike enemies farther out.")
    double radiusBase = 2.5;
    @ConfigDoc(value = "Extra cleave reach in blocks granted by leveling.", impact = "Higher values extend cleave range with level.")
    double radiusFactor = 1.5;
    @ConfigDoc(value = "Base number of secondary targets cleave can strike.", impact = "Higher values cleave more enemies at low levels.")
    int targetCapBase = 2;
    @ConfigDoc(value = "Additional secondary targets unlocked at maximum level.", impact = "Higher values raise the cleave target cap toward its ceiling.")
    int targetCapMaxBonus = 2;
    @ConfigDoc(value = "Fraction of the primary hit's damage dealt to each cleaved target.", impact = "Higher values make cleaved targets take more damage.")
    double damageShareBase = 0.25;
    @ConfigDoc(value = "Extra damage-share fraction granted by leveling.", impact = "Higher values reward leveling with stronger cleave damage.")
    double damageShareFactor = 0.45;
    @ConfigDoc(value = "Durability spent from the axe when a cleave connects.", impact = "Higher values wear the axe out faster when cleaving.")
    int durabilityCost = 1;
    @ConfigDoc(value = "XP granted per cleaved target.", impact = "Higher values accelerate skill progression from cleaving.")
    double xpPerTarget = 4;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 3;
      initialCost = 2;
    }
  }
}
