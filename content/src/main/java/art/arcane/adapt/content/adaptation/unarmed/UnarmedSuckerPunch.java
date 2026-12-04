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

package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

public class UnarmedSuckerPunch extends SimpleAdaptation<UnarmedSuckerPunch.Config> {
  public static final Id ID = Id.adapt("unarmed/sucker_punch");
  private static final Rgb KNOCKOUT_COLOR = new Rgb(255, 255, 255);
  /** The crack shown on a shield a sprint punch knocked down. */
  public static final Id SHIELD_CRACK = LayerLook.declare(Id.adapt("unarmed/shield_crack"), LayerLook.crack(LayerLook.Anchor.OFF_HAND));

  public UnarmedSuckerPunch() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("obsidian"));
    setInterval(4944);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_sucker_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_unarmed_sucker_500", "unarmed.sucker-punch.sucker-punches", 500, 400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("diamond"))
        .key("challenge_unarmed_knockout")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_unarmed_knockout", "unarmed.sucker-punch.one-punch-kills", 50, 1000);
  }


  @Override
  public void addStats(int level, StatLines v) {
    double f = getLevelPercent(level);
    double d = getDamage(f);
    statLore(v, Format.pc(d, 0), 1);
    v.addLore(TextFormat.GRAY + Text.key("adapt.unarmed.sucker_punch.lore2").resolve());
  }

  public double getDamage(double f) {
    return getConfig().baseDamage + (f * getConfig().damageFactor);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    if (!isSuckerPunch(p)) {
      return;
    }
    double factor = getLevelPercent(attack.level());

    if (factor <= 0) {
      return;
    }

    e.setDamage(e.damage() + (UnarmedStrike.fist(e, p) * getDamage(factor)));
    Loc impact = e.entity().location().add(0, 1.0D, 0);
    cue(impact, new FxCue(UnarmedDeclarations.cue("sucker_punch"), starArgs(factor).entity("victim", e.entity().uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          MotionRigs.impact(this, impact, 1.3D, Rgb.of(0xFFE680), 7, FxKind.AESTHETIC, p);
          fx.particle(Particles.CRIT, 8, 0, 0, 0, 0.2D, 0.1D)
            .chord(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 1.0F, 1.8F, Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.7F, 1.4F, Sounds.BLOCK_BASALT_BREAK, 0.9F, 0.55F);
        });
    if (masterworked(p) && e.entity() instanceof PlayerRef blocker && blocker.isBlocking()) {
      int lockTicks = getConfig().masterworkShieldLockTicks;
      blocker.setCooldown(BlockingShields.SHIELD, Math.max(blocker.cooldownTicks(BlockingShields.SHIELD), lockTicks));
      fx(blocker, FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.ITEM_SHIELD_BREAK, 0.9F, 0.8F);
      UnarmedFx.layer(blocker, SHIELD_CRACK, 1, null, lockTicks, null);
    }
    double credited = UnarmedXp.credited(this, p, e.entity(), e.damage());
    xp(p, 6.221 * credited, "sucker-punch");
    addStat(p, "unarmed.sucker-punch.sucker-punches", 1);
    if (e.damage() > 5) {
      xp(p, 0.42 * credited, "bonus-damage");
    }
    if (e.damage() > 5 && !UnarmedFx.registered()) {
      Looks.waveRig(this, e.entity().location(), 1.2D, 0.3D, 5, Rgb.of(0xFFE680), FxKind.AESTHETIC, p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    LastDamage last = victim.lastDamage();
    if (last != null
        && last.damager() instanceof PlayerRef p
        && hasActiveAdaptation(p)
        && p.isSprinting()
        && p.inventory().mainHand().type().isAir()) {
      if (victim.maxHealth() <= last.finalDamage()) {
        addStat(p, "unarmed.sucker-punch.one-punch-kills", 1);
        Loc ko = victim.location().add(0, 1.0D, 0);
        cue(ko, new FxCue(UnarmedDeclarations.cue("knockout"), FxArgs.builder().entity("victim", victim.uuid()).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, p,
            (FxEmitter fx) -> fx.particle(Particles.FLASH, 1, 0, 0, 0, 0, 0)
                .burst(Particles.CRIT, 24, 0.4D)
                .chord(Sounds.ITEM_TOTEM_USE, 0.5F, 1.9F, Sounds.ENTITY_GENERIC_EXPLODE, 0.4F, 1.6F, Sounds.BLOCK_ANVIL_LAND, 0.35F, 1.8F));
        if (UnarmedFx.registered()) {
          return;
        }
        MotionRigs.gust(this, victim.location(), 0.3D, 2.5D, 9, KNOCKOUT_COLOR, FxKind.AESTHETIC, p);
        MotionRigs.impact(this, ko, 1.6D, KNOCKOUT_COLOR, 7, FxKind.AESTHETIC, p);
      }
    }
  }

  /** A sprinting hit with an empty main hand, the punch Sucker Punch and Titan Fists' sprint punch reward. */
  public static boolean isSuckerPunch(PlayerRef p) {
    return p.isSprinting() && p.inventory().mainHand().type().isAir();
  }

  /** The impact star's ray length {@code r}, growing with {@code factor}. */
  static FxArgs.Builder starArgs(double factor) {
    return FxArgs.builder().number("r", 0.45D + (factor * 0.9D));
  }

  @ConfigDescription("Sprint punches with an empty main hand deal extra damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Base Damage for the Unarmed Sucker Punch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double baseDamage = 0.2;
    @ConfigDoc(value = "Controls Damage Factor for the Unarmed Sucker Punch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageFactor = 0.55;
    @ConfigDoc(value = "Ticks a masterworked sprint punch keeps a blocking player's shield down.", impact = "Higher values leave the shield unusable longer.")
    int masterworkShieldLockTicks = 40;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
