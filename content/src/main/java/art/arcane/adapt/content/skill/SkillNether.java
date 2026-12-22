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
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.nether.Fireproof;
import art.arcane.adapt.content.adaptation.nether.NetherAshwalker;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.adaptation.nether.NetherCrimsonFeast;
import art.arcane.adapt.content.adaptation.nether.NetherFireResist;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.adaptation.nether.NetherLavaSwim;
import art.arcane.adapt.content.adaptation.nether.NetherLavaWalker;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaSkin;
import art.arcane.adapt.content.adaptation.nether.NetherNetherrackMason;
import art.arcane.adapt.content.adaptation.nether.NetherPiglinBroker;
import art.arcane.adapt.content.adaptation.nether.NetherSkullYeet;
import art.arcane.adapt.content.adaptation.nether.NetherSoulStrider;
import art.arcane.adapt.content.adaptation.nether.NetherStriderBond;
import art.arcane.adapt.content.adaptation.nether.NetherWitherHarvest;
import art.arcane.adapt.content.adaptation.nether.NetherWitherResist;
import art.arcane.adapt.content.adaptation.nether.Witherbound;
import art.arcane.adapt.content.adaptation.nether.blocks.NetherFuel;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.nether.upgraded.WitherKing;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class SkillNether extends SimpleSkill<SkillNether.Config> {
  public static final Id ID = Id.adapt("nether");
  private final XpSource ore = xpSource("ore", Text.key("adapt.xp_guide.nether.ore"));
  private final XpSource kill = xpSource("kill", Text.key("adapt.xp_guide.nether.kill"));
  private final XpSource wither = xpSource("wither", Text.key("adapt.xp_guide.nether.wither"));
  private final XpSource rose = xpSource("rose", Text.key("adapt.xp_guide.nether.rose"));
  private final Cooldowns witherRoseCooldowns = cooldowns();
  private final Cooldowns witherDamageCooldowns = cooldowns();
  private final Cooldowns witherAttackCooldowns = cooldowns();
  /** Marked when a wither skeleton or a Wither skull hits the player; wither damage pays only while it runs. */
  private final Cooldowns witheredByMob = cooldowns();
  private static final int LAVA_WARD_TICKS = 60;
  private static final long LAVA_SWIM_GAP_MILLIS = 100L;
  private final Map<UUID, Lavaborn> lavaborn = playerState();
  private final Cooldowns lavaSwimPushes = cooldowns();


  public SkillNether() {
    super(ID);
    registerConfiguration(Config.class);
    setInterval(7425);
    setColor(SkillMaterial.NETHER.primary());
    setIcon(Id.minecraft("nether_star"));
    registerAdaptation(NetherWitherResist.ID, NetherWitherResist::new);
    registerAdaptation(NetherSkullYeet.ID, NetherSkullYeet::new);
    registerAdaptation(NetherFireResist.ID, NetherFireResist::new);
    registerAdaptation(NetherLavaWalker.ID, NetherLavaWalker::new);
    registerAdaptation(NetherGhastWard.ID, NetherGhastWard::new);
    registerAdaptation(NetherBlazeLeech.ID, NetherBlazeLeech::new);
    registerAdaptation(NetherPiglinBroker.ID, NetherPiglinBroker::new);
    registerAdaptation(NetherSoulStrider.ID, NetherSoulStrider::new);
    registerAdaptation(NetherMagmaSkin.ID, NetherMagmaSkin::new);
    registerAdaptation(NetherNetherrackMason.ID, NetherNetherrackMason::new);
    registerAdaptation(NetherStriderBond.ID, NetherStriderBond::new);
    registerAdaptation(NetherCrimsonFeast.ID, NetherCrimsonFeast::new);
    registerAdaptation(NetherAshwalker.ID, NetherAshwalker::new);
    registerAdaptation(NetherWitherHarvest.ID, NetherWitherHarvest::new);
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.nether"), Text.key("adapt.mutated.adjective.nether"))
        .fuel(NetherFuel::new)
        .upgrade(Hellwalker.ID, Hellwalker::new,
            List.of(NetherLavaWalker.ID, NetherFireResist.ID, NetherAshwalker.ID, NetherSoulStrider.ID), Set.of())
        .upgrade(WitherKing.ID, WitherKing::new,
            List.of(NetherSkullYeet.ID, NetherWitherResist.ID, NetherWitherHarvest.ID), Set.of())
        .upgrade(Brimstone.ID, Brimstone::new, List.of(NetherMagmaSkin.ID, NetherBlazeLeech.ID, NetherGhastWard.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("block.nether_bricks.break"), Id.minecraft("block.basalt.break"),
            Id.minecraft("item.flintandsteel.use"), Id.minecraft("block.lava.pop")))
        .tint(Rgb.of(0xf08a30))
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_skeleton_skull"))
        .key("challenge_nether_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("nether_star"))
            .key("challenge_nether_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .child(AdaptAdvancement.builder()
                .icon(Id.minecraft("beacon"))
                .key("challenge_nether_5k")
                .frame(AdvancementFrame.CHALLENGE)
                .visibility(AdvancementVisibility.PARENT_GRANTED)
                .build())
            .build())
        .build());
    registerMilestone("challenge_nether_50", "nether.kills", 50, () -> getConfig().getChallengeNetherReward());
    registerMilestone("challenge_nether_500", "nether.kills", 500, () -> getConfig().getChallengeNetherReward() * 3);
    registerMilestone("challenge_nether_5k", "nether.kills", 5000, () -> getConfig().getChallengeNetherReward() * 8);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_rose"))
        .key("challenge_wither_dmg_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("soul_lantern"))
            .key("challenge_wither_dmg_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_wither_dmg_500", "nether.wither.damage", 500, () -> getConfig().getChallengeWitherDmgReward());
    registerMilestone("challenge_wither_dmg_5k", "nether.wither.damage", 5000, () -> getConfig().getChallengeWitherDmgReward() * 3);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bone"))
        .key("challenge_wither_skel_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("wither_skeleton_skull"))
            .key("challenge_wither_skel_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_wither_skel_25", "nether.skeleton.kills", 25, () -> getConfig().getChallengeWitherSkelReward());
    registerMilestone("challenge_wither_skel_250", "nether.skeleton.kills", 250, () -> getConfig().getChallengeWitherSkelReward() * 3);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("nether_star"))
        .key("challenge_wither_boss_1")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("beacon"))
            .key("challenge_wither_boss_10")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_wither_boss_1", "nether.boss.kills", 1, () -> getConfig().getChallengeWitherBossReward());
    registerMilestone("challenge_wither_boss_10", "nether.boss.kills", 10, () -> getConfig().getChallengeWitherBossReward() * 2);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_rose"))
        .key("challenge_roses_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("flower_pot"))
            .key("challenge_roses_100")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_roses_10", "nether.roses.broken", 10, () -> getConfig().getChallengeRosesReward());
    registerMilestone("challenge_roses_100", "nether.roses.broken", 100, () -> getConfig().getChallengeRosesReward() * 3);
    pulseLearners(() -> getConfig().masterworkLavaSightPulseMillis, this::pulseLavaborn);
    registerMastery(Fireproof.ID, Text.key("adapt.skill.nether.mastery.fireproof"), Fireproof.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_FIRE_EXTINGUISH, 0.7F));
    registerMastery(Witherbound.ID, Text.key("adapt.skill.nether.mastery.witherbound"), Witherbound.MEMBERS,
        new Mastery.Voice(Sounds.ENTITY_WITHER_SHOOT, 0.9F));
    registerGroup(Text.key("adapt.skill.nether.group.fire"), List.of(Id.parseAdapt("adapt:nether/fire_resist"), Id.parseAdapt("adapt:nether/ashwalker"), Id.parseAdapt("adapt:nether/magma_skin"), Id.parseAdapt("adapt:nether/blaze_leech"), Id.parseAdapt("adapt:nether/lava_walker"), Id.parseAdapt("adapt:nether/crimson_feast")));
    registerGroup(Text.key("adapt.skill.nether.group.wither"), List.of(Id.parseAdapt("adapt:nether/wither_resist"), Id.parseAdapt("adapt:nether/ghast_ward"), Id.parseAdapt("adapt:nether/wither_harvest"), Id.parseAdapt("adapt:nether/skull_toss")));
    registerGroup(Text.key("adapt.skill.nether.group.exploring"), List.of(Id.parseAdapt("adapt:nether/strider_bond"), Id.parseAdapt("adapt:nether/soul_strider"), Id.parseAdapt("adapt:nether/netherrack_mason"), Id.parseAdapt("adapt:nether/piglin_broker")));
  }


  private static final Id WITHER_ROSE = Id.minecraft("wither_rose");
  private static final Id WITHER_SKELETON = Id.minecraft("wither_skeleton");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id WITHER_SKULL = Id.minecraft("wither_skull");
  /** The longest Wither effect a mob applies: a Wither skull on Hard, 40 seconds. */
  private static final long WITHER_EFFECT_MILLIS = 40_000L;
  private static final Set<Id> NETHER_MOBS = Set.of(Id.minecraft("blaze"), Id.minecraft("ghast"), Id.minecraft("piglin"),
      Id.minecraft("piglin_brute"), Id.minecraft("hoglin"), Id.minecraft("zoglin"), Id.minecraft("magma_cube"),
      Id.minecraft("zombified_piglin"));
  private static final Id NETHER_QUARTZ_ORE = Id.minecraft("nether_quartz_ore");
  private static final Id NETHER_GOLD_ORE = Id.minecraft("nether_gold_ore");
  private static final Id ANCIENT_DEBRIS = Id.minecraft("ancient_debris");

  private boolean isWitherDamageCause(DamageCause cause) {
    return cause == DamageCause.WITHER;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!this.isEnabled() || !(e.entity() instanceof PlayerRef p) || !isWitherDamageCause(e.cause()) || e instanceof EntityDamageByBlockEvent) {
      return;
    }
    shouldReturnForPlayer(p, e, () -> {
      if (witheredByMob.isReady(p.uuid(), WITHER_EFFECT_MILLIS)
          || !witherDamageCooldowns.isReady(p.uuid(), getConfig().getWitherDamageXpCooldown())) {
        return;
      }
      witherDamageCooldowns.mark(p.uuid());
      addStat(p, "nether.wither.damage", e.damage());
      wither.award(p, getConfig().getWitherDamageXp());
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    double oreXp = oreXp(e.block().type());
    if (oreXp > 0D) {
      PlayerRef miner = e.player();
      shouldReturnForPlayer(miner, e, () -> {
        if (XpProvenance.breakXpMultiplier(this, e.block()) > 0D) {
          ore.award(miner, e.block().center(), blockXP(e.block(), oreXp));
        }
      });
      return;
    }
    if (!e.block().type().equals(WITHER_ROSE)) {
      return;
    }

    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      if (XpProvenance.breakXpMultiplier(this, e.block()) <= 0D) {
        return;
      }
      long cooldownMillis = Math.max(0L, (long) getConfig().getWitherRoseBreakCooldown() * 50L);
      if (!witherRoseCooldowns.isReady(p.uuid(), cooldownMillis)) {
        return;
      }

      witherRoseCooldowns.mark(p.uuid());
      addStat(p, "nether.roses.broken", 1);
      Loc roseLocation = e.block().location().add(.5D, .5D, .5D);
      rose.award(p, roseLocation, getConfig().getWitherRoseBreakXp());
      fx(roseLocation, FxPriority.TRANSITION, FxKind.AESTHETIC, p)
          .particle(Particles.SOUL, 6, 0D, 0.1D, 0D, 0.2D, 0.02D)
          .particle(Particles.SMOKE, 4, 0D, 0.1D, 0D, 0.2D, 0.02D)
          .sound(Sounds.PARTICLE_SOUL_ESCAPE, 0.4F, 1.0F);
    });
  }

  double oreXp(Id type) {
    if (NETHER_QUARTZ_ORE.equals(type)) {
      return getConfig().getNetherQuartzOreXp();
    }
    if (NETHER_GOLD_ORE.equals(type)) {
      return getConfig().getNetherGoldOreXp();
    }
    return ANCIENT_DEBRIS.equals(type) ? getConfig().getAncientDebrisXp() : 0D;
  }

  static double netherMobKillXp(double perMaxHealth, double maxHealth) {
    return Double.isFinite(maxHealth) && maxHealth > 0D ? Math.max(0D, perMaxHealth) * maxHealth : 0D;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled()) {
      return;
    }
    LivingRef dead = e.entity();
    PlayerRef p = e.killer();
    if (p == null || GolemKillCredit.isGolemKill(dead)) {
      return;
    }
    shouldReturnForPlayer(p, () -> {
      if (NETHER_MOBS.contains(dead.type())) {
        addStat(p, "nether.kills", 1);
        if (MobOrigin.paysKillReward(this, p, dead)) {
          kill.award(p, dead.location(), netherMobKillXp(getConfig().getNetherMobMaxHealthXpMultiplier(), dead.maxHealth()));
        }
      } else if (dead.type().equals(WITHER_SKELETON)) {
        addStat(p, "nether.kills", 1);
        addStat(p, "nether.skeleton.kills", 1);
        if (MobOrigin.paysKillReward(this, p, dead)) {
          kill.award(p, getConfig().getWitherSkeletonKillXp());
        }
      } else if (dead.type().equals(WITHER)) {
        addStat(p, "nether.kills", 1);
        addStat(p, "nether.boss.kills", 1);
        kill.award(p, getConfig().getWitherKillXp());
        ElementLooks.flames(this, dead.location(), 2.2D, 0.9D, true, 30, FxKind.AESTHETIC, p);
        fx(dead.location().add(0D, 1.0D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, p)
            .column(
Particles.END_ROD, 8, 2.4D)
            .chord(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.7F, 1.0F, Sounds.ENTITY_WITHER_HURT, 0.4F, 0.7F);
      }
    });
  }

  /**
   * A wither skeleton's hit or a Wither's skull withers the player, so the wither damage that follows can pay. A skull
   * a player threw, such as Skull Toss, does not count.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void onWitheredBy(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    boolean mobSkull = damager instanceof ProjectileRef skull && damager.type().equals(WITHER_SKULL)
        && !(skull.shooter() instanceof PlayerRef);
    if (e.entity() instanceof PlayerRef p && (damager.type().equals(WITHER_SKELETON) || mobSkull)) {
      witheredByMob.mark(p.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p)
        || !e.entity().type().equals(WITHER)
        || e.cause() != DamageCause.ENTITY_ATTACK) {
      return;
    }
    shouldReturnForPlayer(p, e, () -> {
      if (!witherAttackCooldowns.isReady(p.uuid(), getConfig().getWitherAttackXpCooldown())) {
        return;
      }
      if (CombatXp.credit(getId().toString(), p, e) <= 0D) {
        return;
      }
      witherAttackCooldowns.mark(p.uuid());
      wither.award(p, getConfig().getWitherAttackXp());
    });
  }

  /**
   * The perk: lava neither burns nor blinds. Fire Resistance holds while any of the player is in lava and is taken
   * back once they leave, the client mod clears the fog while their eyes are under, and being under costs more hunger
   * unless the capstone is bought.
   */
  private void pulseLavaborn(PlayerRef p, long elapsedMillis) {
    if (!masterworked(p) || shouldReturnForPlayer(p) || !NetherLavaSwim.inLava(p)) {
      leaveLava(p);
      return;
    }
    boolean under = NetherLavaSwim.eyesInLava(p);
    Lavaborn before = lavaborn.get(p.uuid());
    boolean warded = NetherLavaSwim.lavaWard(p, lavaWardTicks()) || (before != null && before.warded());
    boolean sighted = (under && NetherLavaSwim.clientSight(p) && NetherLavaSwim.sight(p)) || (before != null && before.sighted());
    float exhaustion = p.exhaustion();
    if (under && before != null && before.under() && exhaustion > before.exhaustion() && !capstone(p)) {
      exhaustion += (float) ((exhaustion - before.exhaustion()) * (Math.max(1D, getConfig().masterworkLavaHungerMultiplier) - 1D));
      p.setExhaustion(exhaustion);
    }
    lavaborn.put(p.uuid(), new Lavaborn(warded, sighted, under, exhaustion));
  }

  /** The perk: lava and the fire it sets never hurt a masterworked player who is in it. */
  @Handle(priority = EventPriority.HIGH)
  public void onLavaBurn(EntityDamageEvent e) {
    if ((e.cause() == DamageCause.LAVA || e.cause() == DamageCause.FIRE_TICK || e.cause() == DamageCause.FIRE)
        && e.entity() instanceof PlayerRef p && masterworked(p) && NetherLavaSwim.inLava(p)) {
      e.setCancelled(true);
      p.setFireTicks(0);
    }
  }

  /** The perk: a masterworked player under lava swims the way they move, as they would in water. */
  @Handle(priority = EventPriority.MONITOR)
  public void onLavaSwim(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    Lavaborn state = lavaborn.get(p.uuid());
    if (state == null || !state.under() || !e.changedPosition() || p.isFlying() || p.vehicle() != null
        || !lavaSwimPushes.isReady(p.uuid(), LAVA_SWIM_GAP_MILLIS)) {
      return;
    }
    Vec3 push = NetherLavaSwim.swimVelocity(e.from(), e.to(), p.velocity(), getConfig().masterworkLavaSwimSpeed);
    if (push != null) {
      lavaSwimPushes.mark(p.uuid());
      p.setVelocity(push);
      p.setFallDistance(0);
    }
  }

  private int lavaWardTicks() {
    return (int) Math.max(LAVA_WARD_TICKS, getConfig().masterworkLavaSightPulseMillis / 25L);
  }

  private void leaveLava(PlayerRef p) {
    Lavaborn state = lavaborn.remove(p.uuid());
    if (state == null) {
      return;
    }
    // The ward kept the lava's fire from ticking down as damage, so it would start burning the moment the ward goes.
    p.setFireTicks(0);
    if (state.warded()) {
      NetherLavaSwim.clearLavaWard(p, lavaWardTicks());
    }
    if (state.sighted()) {
      NetherLavaSwim.clearRegisteredSight(p);
    }
  }

  /** What Lavaborn gave a player in lava, whether their eyes are under, and their exhaustion at the last pulse. */
  private record Lavaborn(boolean warded, boolean sighted, boolean under, float exhaustion) {
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("hunger", Format.f(getConfig().masterworkLavaHungerMultiplier, 1));
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return masterworkPerkValues();
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    for (Adaptation<?> adaptation : getAdaptations()) {
      if (Fireproof.ID.equals(mastery) && adaptation instanceof NetherGhastWard ward) {
        return Map.of("knockback", Format.pc(ward.fireproofKnockbackFactor(), 0));
      }
      if (Witherbound.ID.equals(mastery) && adaptation instanceof NetherSkullYeet skull) {
        return Map.of("radius", Format.f(skull.getConfig().getWitherboundRadius(), 0));
      }
    }
    return Map.of();
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      leaveLava(player);
    }
  }

  @Override
  public boolean isEnabled() {
    return getConfig().enabled;
  }

  public static class Config extends SkillConfig {
    @ConfigDoc(value = "Controls Wither Damage Xp for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double witherDamageXp = 26.0;
    @ConfigDoc(value = "Cooldown in milliseconds between XP awards for taking wither effect damage.", impact = "Higher values reduce repeated wither damage XP frequency; lower values reward ticks more often.")
    private long witherDamageXpCooldown = 1500;
    @ConfigDoc(value = "Controls Wither Attack Xp for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double witherAttackXp = 15;
    @ConfigDoc(value = "Cooldown in milliseconds between XP awards for melee-attacking a wither boss.", impact = "Higher values reduce repeated wither attack XP frequency; lower values reward hits more often.")
    private long witherAttackXpCooldown = 1500;
    @ConfigDoc(value = "Controls Wither Skeleton Kill Xp for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double witherSkeletonKillXp = 225;
    @ConfigDoc(value = "Controls Wither Kill Xp for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double witherKillXp = 900;
    @ConfigDoc(value = "Controls Wither Rose Break Xp for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double witherRoseBreakXp = 125;
    @ConfigDoc(value = "Controls Wither Rose Break Cooldown for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private int witherRoseBreakCooldown = 60 * 20;
    @ConfigDoc(value = "Controls Challenge Nether Reward for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double challengeNetherReward = 500;
    @ConfigDoc(value = "Controls Challenge Wither Damage Reward for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double challengeWitherDmgReward = 500;
    @ConfigDoc(value = "Controls Challenge Wither Skeleton Kill Reward for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double challengeWitherSkelReward = 500;
    @ConfigDoc(value = "Controls Challenge Wither Boss Kill Reward for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double challengeWitherBossReward = 1000;
    @ConfigDoc(value = "Controls Challenge Roses Broken Reward for the Nether skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double challengeRosesReward = 500;
    @ConfigDoc(value = "XP per point of maximum health for killing blazes, ghasts, piglins, piglin brutes, hoglins, zoglins, magma cubes, and zombified piglins.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double netherMobMaxHealthXpMultiplier = 2;
    @ConfigDoc(value = "XP for mining nether quartz ore.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double netherQuartzOreXp = 62.5;
    @ConfigDoc(value = "XP for mining nether gold ore.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double netherGoldOreXp = 52.5;
    @ConfigDoc(value = "XP for mining ancient debris.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double ancientDebrisXp = 105;
    @ConfigDoc(value = "How often a masterworked player is checked for lava to give or take back Lavaborn, in milliseconds.", impact = "Lower values clear the lava fog sooner after you go under.")
    private long masterworkLavaSightPulseMillis = 500;
    @ConfigDoc(value = "Masterwork: speed in blocks per tick a masterworked player swims under lava.", impact = "Higher values swim faster; 0.2 matches swimming in water.")
    private double masterworkLavaSwimSpeed = 0.2D;
    @ConfigDoc(value = "Masterwork: how many times faster hunger drains while a masterworked player's eyes are under lava.", impact = "Higher values make lava swimming cost more food.")
    private double masterworkLavaHungerMultiplier = 2D;

    public Config() {
    }

    public double getWitherDamageXp() {
      return witherDamageXp;
    }

    public long getWitherDamageXpCooldown() {
      return witherDamageXpCooldown;
    }

    public double getWitherAttackXp() {
      return witherAttackXp;
    }

    public long getWitherAttackXpCooldown() {
      return witherAttackXpCooldown;
    }

    public double getWitherSkeletonKillXp() {
      return witherSkeletonKillXp;
    }

    public double getWitherKillXp() {
      return witherKillXp;
    }

    public double getWitherRoseBreakXp() {
      return witherRoseBreakXp;
    }

    public int getWitherRoseBreakCooldown() {
      return witherRoseBreakCooldown;
    }

    public double getChallengeNetherReward() {
      return challengeNetherReward;
    }

    public double getChallengeWitherDmgReward() {
      return challengeWitherDmgReward;
    }

    public double getChallengeWitherSkelReward() {
      return challengeWitherSkelReward;
    }

    public double getChallengeWitherBossReward() {
      return challengeWitherBossReward;
    }

    public double getChallengeRosesReward() {
      return challengeRosesReward;
    }

    public double getNetherMobMaxHealthXpMultiplier() {
      return netherMobMaxHealthXpMultiplier;
    }

    public double getNetherQuartzOreXp() {
      return netherQuartzOreXp;
    }

    public double getNetherGoldOreXp() {
      return netherGoldOreXp;
    }

    public double getAncientDebrisXp() {
      return ancientDebrisXp;
    }
  }
}
