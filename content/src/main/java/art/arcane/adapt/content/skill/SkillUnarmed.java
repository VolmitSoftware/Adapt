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

package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.adaptation.unarmed.HeavyHands;
import art.arcane.adapt.content.adaptation.unarmed.Rushdown;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedBatteringCharge;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGlassCannon;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGrapple;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedIronFists;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPower;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressurePoint;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedShockwaveClap;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSuckerPunch;
import art.arcane.adapt.content.adaptation.unarmed.Wrestler;
import art.arcane.adapt.content.adaptation.unarmed.blocks.UnarmedFuel;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class SkillUnarmed extends SimpleSkill<SkillUnarmed.Config> {
  public static final Id ID = Id.adapt("unarmed");
  /** When each masterworked player last started sneaking, in milliseconds. */
  private final Map<UUID, Long> crouched = playerState();
  private final XpSource combat = xpSource("combat", Text.key("adapt.xp_guide.unarmed.combat"));
  private final XpSource kill = xpSource("kill", Text.key("adapt.xp_guide.unarmed.kill"));
  private final Cooldowns cooldowns = cooldowns();

  public SkillUnarmed() {
    super(ID);
    registerConfiguration(Config.class);
    setColor(SkillMaterial.UNARMED.primary());
    setInterval(2579);
    registerAdaptation(UnarmedSuckerPunch.ID, UnarmedSuckerPunch::new);
    registerAdaptation(UnarmedPower.ID, UnarmedPower::new);
    registerAdaptation(UnarmedGlassCannon.ID, UnarmedGlassCannon::new);
    registerAdaptation(UnarmedBatteringCharge.ID, UnarmedBatteringCharge::new);
    registerAdaptation(UnarmedComboChain.ID, UnarmedComboChain::new);
    registerAdaptation(UnarmedDisarm.ID, UnarmedDisarm::new);
    registerAdaptation(UnarmedPressurePoint.ID, UnarmedPressurePoint::new);
    registerAdaptation(UnarmedShockwaveClap.ID, UnarmedShockwaveClap::new);
    registerAdaptation(UnarmedIronFists.ID, UnarmedIronFists::new);
    registerAdaptation(UnarmedGrapple.ID, UnarmedGrapple::new);
    registerAdaptation(UnarmedSecondWind.ID, UnarmedSecondWind::new);
    registerAdaptation(UnarmedMeditation.ID, UnarmedMeditation::new);
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.unarmed"), Text.key("adapt.mutated.adjective.unarmed"))
        .fuel(UnarmedFuel::new)
        .upgrade(TitanFists.ID, TitanFists::new,
            List.of(UnarmedPower.ID, UnarmedIronFists.ID, UnarmedGlassCannon.ID, UnarmedSuckerPunch.ID, UnarmedBatteringCharge.ID), Set.of())
        .upgrade(UnbrokenCombo.ID, UnbrokenCombo::new,
            List.of(UnarmedComboChain.ID, UnarmedPressurePoint.ID, UnarmedDisarm.ID), Set.of())
        .upgrade(SeismicThrow.ID, SeismicThrow::new, List.of(UnarmedGrapple.ID, UnarmedShockwaveClap.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("entity.player.attack.knockback"), Id.minecraft("entity.player.attack.strong"),
            Id.minecraft("item.armor.equip_generic"), Id.minecraft("block.wool.hit")))
        .tint(Rgb.of(0xf0b898))
        .build());
    setIcon(Id.minecraft("fire_charge"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("fire_charge"))
        .key("challenge_unarmed_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("blaze_powder"))
            .key("challenge_unarmed_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .child(AdaptAdvancement.builder()
                .icon(Id.minecraft("nether_star"))
                .key("challenge_unarmed_10k")
                .frame(AdvancementFrame.CHALLENGE)
                .visibility(AdvancementVisibility.PARENT_GRANTED)
                .build())
            .build())
        .build());
    registerMilestone("challenge_unarmed_100", "unarmed.hits", 100, () -> getConfig().challengeUnarmedReward);
    registerMilestone("challenge_unarmed_1k", "unarmed.hits", 1000, () -> getConfig().challengeUnarmedReward * 3);
    registerMilestone("challenge_unarmed_10k", "unarmed.hits", 10000, () -> getConfig().challengeUnarmedReward * 8);

    // Chain 2 - Unarmed Damage
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("fire_charge"))
        .key("challenge_unarmed_dmg_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("blaze_rod"))
            .key("challenge_unarmed_dmg_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_dmg_1k", "unarmed.damage", 1000, () -> getConfig().challengeUnarmedDmgReward);
    registerMilestone("challenge_unarmed_dmg_10k", "unarmed.damage", 10000, () -> getConfig().challengeUnarmedDmgReward * 3);

    // Chain 3 - Unarmed Kills
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("rotten_flesh"))
        .key("challenge_unarmed_kills_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("zombie_head"))
            .key("challenge_unarmed_kills_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_kills_25", "unarmed.kills", 25, () -> getConfig().challengeUnarmedKillsReward);
    registerMilestone("challenge_unarmed_kills_250", "unarmed.kills", 250, () -> getConfig().challengeUnarmedKillsReward * 3);

    // Chain 4 - Unarmed Criticals
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("sugar"))
        .key("challenge_unarmed_crit_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("fermented_spider_eye"))
            .key("challenge_unarmed_crit_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_crit_25", "unarmed.critical", 25, () -> getConfig().challengeUnarmedCritReward);
    registerMilestone("challenge_unarmed_crit_250", "unarmed.critical", 250, () -> getConfig().challengeUnarmedCritReward * 3);

    // Chain 5 - Unarmed Heavy Hits
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("tnt"))
        .key("challenge_unarmed_heavy_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("end_crystal"))
            .key("challenge_unarmed_heavy_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_heavy_25", "unarmed.heavy", 25, () -> getConfig().challengeUnarmedHeavyReward);
    registerMilestone("challenge_unarmed_heavy_250", "unarmed.heavy", 250, () -> getConfig().challengeUnarmedHeavyReward * 3);
    registerMastery(HeavyHands.ID, Text.key("adapt.skill.unarmed.mastery.heavy_hands"), HeavyHands.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_GLASS_BREAK, 0.7F));
    registerMastery(Rushdown.ID, Text.key("adapt.skill.unarmed.mastery.rushdown"), Rushdown.MEMBERS,
        new Mastery.Voice(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.84F));
    registerMastery(Wrestler.ID, Text.key("adapt.skill.unarmed.mastery.wrestler"), Wrestler.MEMBERS,
        new Mastery.Voice(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.94F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p)
        || !checkValidEntity(e.entity())
        || ItemKinds.isMelee(p.inventory().mainHand())) {
      return;
    }

    shouldReturnForPlayer(p, e, () -> {
      if (p.isInvulnerable()) {
        return;
      }

      if (!cooldowns.isReady(p.uuid(), getConfig().cooldownDelay)) {
        return;
      }
      double creditedDamage = CombatXp.credit(getId().toString(), p, e);
      if (creditedDamage <= 0D) {
        return;
      }
      PlayerProfile a = getPlayer(p);
      a.addStat("unarmed.hits", 1);
      a.addStat("unarmed.damage", creditedDamage);
      if (p.fallDistance() > 0 && !p.isOnGround()) {
        a.addStat("unarmed.critical", 1);
      }
      if (creditedDamage > 6) {
        a.addStat("unarmed.heavy", 1);
      }
      cooldowns.mark(p.uuid());
      combat.award(p, e.entity().location(), getConfig().damageXPMultiplier * creditedDamage);
    });
  }

  @Handle
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && masterworked(e.player())) {
      crouched.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  /**
   * The masterwork perk: sneaking bare-handed halves damage from the front, and a sneak timed just before a projectile
   * lands deflects it and feeds the Combo Chain.
   */
  @Handle(priority = EventPriority.HIGH)
  public void ironBody(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || !p.isSneaking() || !masterworked(p)
        || !p.inventory().mainHand().type().isAir() || !frontal(p, e.damager())) {
      return;
    }
    shouldReturnForPlayer(p, () -> {
      Long crouch = crouched.get(p.uuid());
      if (e.cause() == DamageCause.PROJECTILE && crouch != null
          && System.currentTimeMillis() - crouch <= getConfig().masterworkDeflectMillis) {
        e.setCancelled(true);
        if (capstone(p) && e.damager() instanceof ProjectileRef projectile) {
          returnToShooter(p, projectile);
        }
        UnarmedComboChain chain = UnarmedComboChain.learned(p);
        if (chain != null) {
          chain.grant(p, getConfig().masterworkDeflectStacks);
        }
        fx(p.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, p)
            .particle(Particles.CRIT, 8, 0, 0, 0, 0.3D, 0.1D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.5F, Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.5F, 1.2F);
        return;
      }
      e.setDamage(e.damage() * (1D - getConfig().masterworkFrontalBlock));
      fx(p.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, p)
          .sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 0.7F);
    });
  }

  /** The capstone: a deflected projectile turns back at its shooter at its own speed, as the player's shot. */
  private static void returnToShooter(PlayerRef p, ProjectileRef projectile) {
    if (!(projectile.shooter() instanceof LivingRef shooter) || shooter.uuid().equals(p.uuid())) {
      return;
    }
    double speed = projectile.velocity().length();
    AdaptApi.scheduler().runEntity(projectile, () -> {
      if (!projectile.isValid() || !shooter.isValid() || shooter.isDead()
          || !shooter.location().sameWorld(projectile.location())) {
        return;
      }
      Vec3 aim = shooter.location().add(0D, shooter.height() * 0.5D, 0D).position().subtract(projectile.location().position());
      if (aim.lengthSquared() < 1.0E-6D) {
        return;
      }
      projectile.setShooter(p);
      projectile.setVelocity(aim.normalize().multiply(speed));
    }, 1L);
  }

  private static boolean frontal(PlayerRef p, EntityRef source) {
    Vec3 toward = source.location().position().subtract(p.location().position()).withY(0D);
    Vec3 facing = p.location().direction().withY(0D);
    return toward.lengthSquared() < 1.0E-6D || facing.lengthSquared() < 1.0E-6D || toward.dot(facing) > 0D;
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      crouched.remove(player.uuid());
    }
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    if (Rushdown.ID.equals(mastery)) {
      for (Adaptation<?> adaptation : getAdaptations()) {
        if (adaptation instanceof UnarmedComboChain chain) {
          return Map.of("stacks", String.valueOf(chain.rushdownOpeningStacks()));
        }
      }
    }
    return Map.of();
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("block", Format.pc(getConfig().masterworkFrontalBlock, 0),
        "window", Format.duration((double) getConfig().masterworkDeflectMillis, 0),
        "stacks", String.valueOf(getConfig().masterworkDeflectStacks));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (e.killer() == null || GolemKillCredit.isGolemKill(victim)) {
      return;
    }
    PlayerRef p = e.killer();

    shouldReturnForPlayer(p, () -> {
      PlayerProfile a = getPlayer(p);
      ItemRef hand = a.player().inventory().mainHand();

      if (!ItemKinds.isMelee(hand)) {
        a.addStat("unarmed.kills", 1);
        if (!e.platformCancelled() && checkValidEntity(victim) && MobOrigin.paysKillReward(this, p, victim)) {
          kill.award(p, victim.location(), getConfig().killXp);
        }
        if (victim.has(EntityTrait.BOSS)) {
          Looks.gather(this, victim.location(), 1.2D, 2.4D, 14, null, FxKind.AESTHETIC, p);
          fx(victim.location().add(0, 1.2D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, p)
              .burst(Particles.TOTEM, 16, 0.5D)
              .chord(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.7F, 1.1F, Sounds.ENTITY_PLAYER_LEVELUP, 0.5F, 1.4F);
        }
      }
    });
  }


  protected static class Config extends SkillConfig {
    @ConfigDoc(value = "XP per health point of unarmed damage dealt; 5 pays 10 XP per heart.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageXPMultiplier = 5.0;
    @ConfigDoc(value = "XP for killing a mob while the main hand holds no weapon or tool.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double killXp = 300;
    @ConfigDoc(value = "Controls Cooldown Delay for the Unarmed skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long cooldownDelay = 1250;
    @ConfigDoc(value = "Controls Challenge Unarmed Reward for the Unarmed skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeUnarmedReward = 500;
    @ConfigDoc(value = "Controls Challenge Unarmed Damage Reward for the Unarmed skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeUnarmedDmgReward = 500;
    @ConfigDoc(value = "Controls Challenge Unarmed Kills Reward for the Unarmed skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeUnarmedKillsReward = 750;
    @ConfigDoc(value = "Controls Challenge Unarmed Critical Reward for the Unarmed skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeUnarmedCritReward = 750;
    @ConfigDoc(value = "Controls Challenge Unarmed Heavy Reward for the Unarmed skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeUnarmedHeavyReward = 750;
    @ConfigDoc(value = "Masterwork: share of frontal damage a bare-handed sneak blocks.", impact = "Higher values block more; 0.5 halves the hit.")
    double masterworkFrontalBlock = 0.5D;
    @ConfigDoc(value = "Masterwork: how long after starting a sneak a projectile is deflected, in milliseconds.", impact = "Higher values make the deflect easier to time.")
    long masterworkDeflectMillis = 300L;
    @ConfigDoc(value = "Masterwork: Combo Chain stacks a deflect adds.", impact = "Higher values build the combo faster from deflects.")
    int masterworkDeflectStacks = 2;

    public Config() {
    }
  }
}
