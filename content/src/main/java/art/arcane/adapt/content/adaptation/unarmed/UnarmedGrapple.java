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

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

public class UnarmedGrapple extends SimpleAdaptation<UnarmedGrapple.Config> {
  public static final Id ID = Id.adapt("unarmed/grapple");
  private static final Set<BiPredicate<PlayerRef, BlockRef>> BLOCK_GRABS = ConcurrentHashMap.newKeySet();
  private final UnarmedShockwave landing = new UnarmedShockwave(this, (PlayerRef player, List<LivingRef> hits) -> {
  });
  private final UnarmedGrab grab = new UnarmedGrab(this, playerState(), playerState(), cooldowns(),
      () -> getConfig().grabTimeoutMillis, this::getThrow, this::hurled, this::impacted);

  public UnarmedGrapple() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("lead"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_grapple_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond"))
            .key("challenge_unarmed_grapple_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_grapple_100", "unarmed.grapple.hurled-mobs", 100, 400);
    registerMilestone("challenge_unarmed_grapple_1k", "unarmed.grapple.hurled-mobs", 1000, 1500);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    grab.forget(player.player());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, UnarmedPreferences.TARGETS, UnarmedPreferences.RELEASE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getForce(level), 1), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getCooldownMillis(level), 1), 2);
    statLore(v, TextFormat.RED, "- ", Format.f(getConfig().exhaustionPerThrow, 1), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void guardCarrier(EntityDamageByEntityEvent event) {
    grab.guardCarrier(event);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    if (!UnarmedHands.bare(p)) {
      return;
    }

    if (grab.strike(p, attack.target(), attack.level())) {
      // The hand closes on the creature instead of punching it away.
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      grab.unsneak(e.player());
    }
  }

  @Override
  protected void onRuntimeActivated() {
    grab.open();
  }

  @Override
  public void unregister() {
    grab.close();
    super.unregister();
  }

  private void hurled(PlayerRef player, LivingRef target) {
    if (UnarmedXp.pays(this, player, target)) {
      xp(player, getConfig().xpPerHurl, "grapple");
    }
    addStat(player, "unarmed.grapple.hurled-mobs", 1);
    if (!HoldPort.current().available()) {
      boolean push = masterworked(player);
      UnarmedGrab.followLanding(target, getConfig().masterworkMaxFlightTicks, () -> land(player, target, push));
    }
  }

  private void impacted(HoldImpact impact) {
    if (impact.hold().holder() instanceof PlayerRef player && impact.thrown() instanceof LivingRef target) {
      boolean push = masterworked(player);
      AdaptApi.scheduler().runEntity(target, () -> land(player, target, push));
    }
  }

  private void land(PlayerRef player, LivingRef target, boolean push) {
    UnarmedGrab.landed(player, target);
    Fx.cue(this, target, FxCue.of(UnarmedDeclarations.cue("hurl_land")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, 3, 0, 0.08D, 0, 0.14D, 0.015D)
            .sound(Sounds.ENTITY_PLAYER_SMALL_FALL, 0.65F, 0.8F));
    if (!push) {
      return;
    }
    int candidateLimit = UnarmedShockwave.candidateLimit(getConfig().masterworkLandingMaxTargets);
    landing.push(new UnarmedShockwave.Wave(player, target.location(), Vec3.ZERO, getConfig().masterworkLandingRange,
        getConfig().masterworkLandingForce, getConfig().masterworkLandingUpwardForce, 0D, UnarmedShockwave.FULL_CIRCLE,
        candidateLimit, UnarmedShockwave.affectedLimit(candidateLimit, candidateLimit),
        0, Set.of(player.uuid(), target.uuid())));
  }

  /**
   * Grapple's carrier hold on {@code target} for at most {@code ticks}, under its claim, boss and target rules;
   * {@code allowSword} lets a sword stay in the main hand. False without Grapple.
   */
  public boolean grab(PlayerRef player, LivingRef target, int ticks, boolean allowSword) {
    ItemRef main = player.inventory().mainHand();
    if (ItemKinds.isTool(player.inventory().offHand()) || (ItemKinds.isTool(main) && !(allowSword && ItemKinds.isSword(main)))) {
      return false;
    }
    return grab.grab(player, target, getActiveLevel(player), ticks * 50L);
  }

  /** The damage Grapple's landing deals at the player's level; 0 without Grapple. */
  public double landingDamage(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0D : getConfig().landingDamageBase + (getLevelPercent(level) * getConfig().landingDamageFactor);
  }

  /**
   * Offers a grapple-key grab aimed at a block, with no creature in reach, to {@code grab}; the first listener that
   * returns true takes it and owns what follows.
   */
  public static Subscription onBlockGrab(BiPredicate<PlayerRef, BlockRef> grab) {
    BLOCK_GRABS.add(grab);
    return () -> BLOCK_GRABS.remove(grab);
  }

  static boolean offerBlock(PlayerRef player, BlockRef block) {
    for (BiPredicate<PlayerRef, BlockRef> listener : BLOCK_GRABS) {
      if (listener.test(player, block)) {
        return true;
      }
    }
    return false;
  }

  static void grabFx(Adaptation<?> owner, PlayerRef p, LivingRef victim) {
    Fx.cue(owner, victim, FxCue.of(UnarmedDeclarations.cue("grab")), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.chord(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.7F, 0.7F, Sounds.BLOCK_NOTE_BLOCK_BASEDRUM, 0.3F, 0.8F));
  }

  static void strainFx(Adaptation<?> owner, PlayerRef p, LivingRef victim) {
    Fx.cue(owner, victim, FxCue.of(UnarmedDeclarations.cue("strain")), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.sound(Id.minecraft("entity.player.attack.weak"), 0.5F, 0.6F));
  }

  static void hurlFx(Adaptation<?> owner, PlayerRef cause, LivingRef target, Vec3 velocity) {
    FxArgs args = FxArgs.builder().vector("velocity", velocity).build();
    Fx.cue(owner, target, new FxCue(UnarmedDeclarations.cue("hurl"), args), FxPriority.COMBAT, FxKind.AESTHETIC, cause,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, 2, 0, 0.6D, 0, 0.12D, 0.03D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.8F, 1.2F));
  }

  int wrestlerWeaknessAmplifier() {
    return Math.max(0, getConfig().masteryWrestlerWeaknessAmplifier);
  }

  private UnarmedGrab.Throw getThrow(int level) {
    return new UnarmedGrab.Throw(getForce(level), getConfig().upwardBoost + (getLevelPercent(level) * getConfig().upwardBoostFactor),
        getConfig().maxHurlRange, getCooldownMillis(level), getConfig().exhaustionPerThrow,
        getConfig().maxHoldMassBase + (getLevelPercent(level) * getConfig().maxHoldMassFactor));
  }

  private double getForce(int level) {
    return getConfig().forceBase + (getLevelPercent(level) * getConfig().forceFactor);
  }

  private long getCooldownMillis(int level) {
    return Math.max(1000L, (long) Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisFactor)));
  }

  @ConfigDescription("Sneak-punch a target to grab it, then hurl it where you look.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base hurl force at level 1.", impact = "Higher values throw grabbed targets further.")
    double forceBase = 0.9;
    @ConfigDoc(value = "Additional hurl force granted at max level.", impact = "Higher values throw grabbed targets further as levels increase.")
    double forceFactor = 1.4;
    @ConfigDoc(value = "Base upward component added to the hurl velocity.", impact = "Higher values arc thrown mobs higher.")
    double upwardBoost = 0.2;
    @ConfigDoc(value = "Additional upward hurl component granted at max level.", impact = "Higher values arc thrown mobs higher as levels increase.")
    double upwardBoostFactor = 0.25;
    @ConfigDoc(value = "Maximum distance in blocks a grabbed target can be hurled from.", impact = "Higher values let the grab persist over larger gaps.")
    double maxHurlRange = 6;
    @ConfigDoc(value = "Milliseconds before an unused grab expires.", impact = "Higher values keep the grab primed for longer.")
    long grabTimeoutMillis = 5000;
    @ConfigDoc(value = "Base grapple cooldown in milliseconds at level 1.", impact = "Higher values make the ability usable less often.")
    double cooldownMillisBase = 9000;
    @ConfigDoc(value = "Cooldown reduction in milliseconds granted at max level.", impact = "Higher values make the ability recharge faster as levels increase.")
    double cooldownMillisFactor = 5000;
    @ConfigDoc(value = "Exhaustion added to the player per hurled mob.", impact = "Higher values drain saturation and food faster with each throw. Set to 0 to disable the exhaustion cost.")
    double exhaustionPerThrow = 2.0;
    @ConfigDoc(value = "XP granted per hurled target.", impact = "Higher values speed up unarmed skill progression from grapples.")
    double xpPerHurl = 32;
    @ConfigDoc(value = "Heaviest creature a real hold can lift at level 1, where holds exist.", impact = "Higher values let low levels hold bigger creatures.")
    double maxHoldMassBase = 40;
    @ConfigDoc(value = "Extra holdable mass granted at max level, where holds exist.", impact = "Higher values let high levels hold bigger creatures.")
    double maxHoldMassFactor = 80;
    @ConfigDoc(value = "Radius in blocks of the masterwork shockwave where a hurled creature lands.", impact = "Higher values push enemies further from the landing.")
    double masterworkLandingRange = 2.5;
    @ConfigDoc(value = "Knockback of the masterwork landing shockwave.", impact = "Higher values push enemies further.")
    double masterworkLandingForce = 0.7;
    @ConfigDoc(value = "Upward part of the masterwork landing shockwave knockback.", impact = "Higher values pop enemies into the air.")
    double masterworkLandingUpwardForce = 0.3;
    @ConfigDoc(value = "Most enemies one masterwork landing shockwave pushes.", impact = "Lower values cap the shockwave in crowds; clamped to 16.")
    int masterworkLandingMaxTargets = 8;
    @ConfigDoc(value = "Damage a hurled creature takes where Grapple lands it at level 1, as pairs deal it.", impact = "Higher values make landings hurt more.")
    double landingDamageBase = 2;
    @ConfigDoc(value = "Additional landing damage granted at max level.", impact = "Higher values make landings hurt more as levels increase.")
    double landingDamageFactor = 4;
    @ConfigDoc(value = "Longest a hurl is followed for its landing, in ticks.", impact = "Higher values catch landings after longer flights.")
    int masterworkMaxFlightTicks = 60;
    @ConfigDoc(value = "Mastery Wrestler: Weakness amplifier on a grabbed player while held; 0 is Weakness I.", impact = "Higher values weaken held players more.")
    int masteryWrestlerWeaknessAmplifier = 0;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
