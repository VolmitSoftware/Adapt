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

package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.skill.SwordsDeclarations;

public class SwordsRiposteWindow extends SimpleAdaptation<SwordsRiposteWindow.Config> {
  public static final Id ID = Id.adapt("sword/riposte_window");
  private static final Rgb GOLD = Rgb.of(0xFFC94A);
  private static final Id SLOWNESS = Id.minecraft("slowness");
  public final Map<UUID, Long> riposteUntil = playerState();
  private static final long CLIENT_GRACE_MILLIS = 100L;
  private static final Id EDGE_TINT = Id.adapt("screen/edge_tint");
  private final Map<UUID, FxAttach> rings = playerState();

  public SwordsRiposteWindow() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("golden_chestplate"));
    setInterval(2100);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_riposte_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_sword"))
            .key("challenge_swords_riposte_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_riposte_200", "swords.riposte.ripostes-landed", 200, 400);
    registerMilestone("challenge_swords_riposte_2500", "swords.riposte.ripostes-landed", 2500, 1500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_swords_riposte_3in5")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getWindowMillis(level), 1), 1);
    statLore(v, Format.pc(getDamageBonus(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender) {
      armRiposte(defender);
    }

    if (!(e.damager() instanceof PlayerRef attacker)) {
      return;
    }

    long now = System.currentTimeMillis();
    long until = riposteUntil.getOrDefault(attacker.uuid(), 0L);
    if (until < now) {
      return;
    }

    MeleeContext combat = SwordsHits.melee(this, e);
    if (combat == null) {
      return;
    }

    attacker = combat.attacker();
    e.setDamage(e.damage() * (1D + getDamageBonus(combat.level())) * SingleCombat.riposte(this, attacker, combat.target()));
    if (masterworked(attacker)) {
      throwBack(attacker, combat.target());
    }
    riposteUntil.remove(attacker.uuid());
    HudStatus.clear(attacker.uuid(), this, HudGlyph.DURATION);
    ringOf(attacker).end();
    cue(attacker.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_RIPOSTE_LANDED,
            FxArgs.builder().vector("direction", attacker.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
        (FxEmitter fx) -> fx
            .particle(Particles.SWEEP_ATTACK, 2, 0, 0, 0, 0.1D, 0.02D)
            .particle(Particles.CRIT, 10, 0, 0, 0, 0.3D, 0.1D)
            .dustBurst(GOLD, 3, 0.3D, 1.0F)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.6F, Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 1.2F, Sounds.BLOCK_ANVIL_LAND, 0.25F, 1.8F));
    xp(attacker, CombatXp.effectiveDamage(e.damage(), combat.target().health()) * getConfig().xpPerBuffedDamage);
    addStat(attacker, "swords.riposte.ripostes-landed", 1);

    long riposteWindowStart = getStorageLong(attacker, "riposteWindowStart", 0L);
    int riposteWindowCount = getStorageInt(attacker, "riposteWindowCount", 0);
    if (now - riposteWindowStart > 5000L) {
      riposteWindowStart = now;
      riposteWindowCount = 1;
    } else {
      riposteWindowCount++;
    }
    setStorage(attacker, "riposteWindowStart", riposteWindowStart);
    setStorage(attacker, "riposteWindowCount", riposteWindowCount);
    if (riposteWindowCount >= 3 && grantOnce(attacker, "challenge_swords_riposte_3in5")) {
      cue(attacker.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_CHALLENGE, FxArgs.builder().integer("variant", 3).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, attacker, (FxEmitter emitter) -> emitter
              .burst(Particles.TOTEM, 10, 0.4D)
              .particle(Particles.FLASH, 1, 0, 0, 0, 0, 0)
              .sound(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1F));
    }
  }

  /** Masterwork: the riposte throws the attacker away from the player and slows it. */
  private void throwBack(PlayerRef player, LivingRef target) {
    Vec3 push = target.location().position().subtract(player.location().position()).withY(0D);
    if (push.lengthSquared() < 1.0E-6D) {
      push = player.location().direction().withY(0D);
    }
    Vec3 away = push.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : push.normalize();
    target.setVelocity(away.multiply(getConfig().masterworkThrowSpeed).withY(getConfig().masterworkThrowLift));
    target.addEffect(EffectInstance.of(SLOWNESS, (int) Math.max(1L, getConfig().masterworkSlowMillis / 50L),
        getConfig().masterworkSlowAmplifier).withParticles(false));
  }

  /** Whether the defender is blocking with a shield in either hand. */
  public static boolean shieldBlocking(PlayerRef defender) {
    return defender.isBlocking() && (BlockingShields.isShield(defender.inventory().offHand())
        || BlockingShields.isShield(defender.inventory().mainHand()));
  }

  /** Whether a blocked hit on {@code defender} arms this riposte, so no other riposte arms on the same block. */
  public boolean arms(PlayerRef defender) {
    return getActiveLevel(defender) > 0 && shieldBlocking(defender);
  }

  /** Arms the riposte for a hit the defender parried with the blade alone; false when the adaptation is not learned. */
  public boolean armParried(PlayerRef defender) {
    int level = getActiveLevel(defender);
    if (level <= 0) {
      return false;
    }
    arm(defender, level);
    return true;
  }

  /**
   * Opens the counter for the player's next sword hit, as a block would, without the ring or the screen tint; the
   * window belongs to the player, so the counter is not bound to {@code target}. False without Riposte Window or when
   * the player may not harm the target.
   */
  public boolean counter(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    if (level <= 0 || !canDamageTarget(player, target)) {
      return false;
    }
    riposteUntil.merge(player.uuid(), System.currentTimeMillis() + getWindowMillis(level), Math::max);
    return true;
  }

  private void armRiposte(PlayerRef defender) {
    if (arms(defender)) {
      arm(defender, getActiveLevel(defender));
    }
  }

  private void arm(PlayerRef defender, int level) {

    long now = System.currentTimeMillis();
    HudStatus.duration(defender.uuid(), this, now, getWindowMillis(level));
    int windowTicks = Math.max(4, (int) (getWindowMillis(level) / 50L));
    ringOf(defender).end();
    FxAttach ring = Fx.attach(this, defender, new FxCue(SwordsDeclarations.CUE_RIPOSTE,
        FxArgs.builder().integer("window_ticks", windowTicks).build()), FxKind.FUNCTIONAL, defender);
    riposteUntil.put(defender.uuid(), now + getWindowMillis(level) + (ring.active() ? CLIENT_GRACE_MILLIS : 0L));
    if (ring.active()) {
      rings.put(defender.uuid(), ring);
      FidelityKit.screen(defender, new ScreenFx(EDGE_TINT, 0.35F, 3, Math.max(0, windowTicks - 3), 3, GOLD));
      return;
    }
    GearRigs.stroke(BrushPath.CUT, this, defender.location().add(0D, 0.1D, 0D), Vec3.UP, 1.2D, 0.3D, GearRigs.glass(GOLD), windowTicks, FxKind.FUNCTIONAL, defender,
        GearRigs.EVERYONE);
    timeline(defender, FxKind.FUNCTIONAL, defender)
        .duration(windowTicks)
        .priority(FxPriority.TRANSITION)
        .cullRadius(20D)
        .frame((fx, tick, progress) -> {
          if (tick == 0) {
            fx.chord(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 0.9F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3F, 1.2F);
          }
        })
        .start();
  }

  private FxAttach ringOf(PlayerRef player) {
    FxAttach ring = rings.remove(player.uuid());
    return ring == null ? FxAttach.NONE : ring;
  }

  public long getWindowMillis(int level) {
    return Math.max(150L, (long) Math.round(getConfig().windowMillisBase + (getLevelPercent(level) * getConfig().windowMillisFactor)));
  }

  public double getDamageBonus(int level) {
    return getConfig().damageBonusBase + (getLevelPercent(level) * getConfig().damageBonusFactor);
  }


  @ConfigDescription("Blocking with a shield arms a short riposte window for your next sword strike.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Window Millis Base for the Swords Riposte Window adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double windowMillisBase = 350;
    @ConfigDoc(value = "Controls Window Millis Factor for the Swords Riposte Window adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double windowMillisFactor = 550;
    @ConfigDoc(value = "Controls Damage Bonus Base for the Swords Riposte Window adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageBonusBase = 0.22;
    @ConfigDoc(value = "Controls Damage Bonus Factor for the Swords Riposte Window adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageBonusFactor = 0.75;
    @ConfigDoc(value = "Controls Xp Per Buffed Damage for the Swords Riposte Window adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBuffedDamage = 1.8;
    @ConfigDoc(value = "Masterwork: speed the riposte throws the attacker back with.", impact = "Higher values throw the attacker farther.")
    double masterworkThrowSpeed = 1.05D;
    @ConfigDoc(value = "Masterwork: upward lift of the riposte throw.", impact = "Higher values toss the attacker higher.")
    double masterworkThrowLift = 0.35D;
    @ConfigDoc(value = "Masterwork: how long the riposted attacker is slowed, in milliseconds.", impact = "Higher values keep it slow longer.")
    long masterworkSlowMillis = 1500L;
    @ConfigDoc(value = "Masterwork: slowness amplifier on the riposted attacker; 0 is Slowness I.", impact = "Higher values slow it more.")
    int masterworkSlowAmplifier = 1;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
