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
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntBiFunction;

public class UnarmedSecondWind extends SimpleAdaptation<UnarmedSecondWind.Config> {
  public static final Id ID = Id.adapt("unarmed/second_wind");
  public static final Id REGENERATION = Id.minecraft("regeneration");
  private static final DataKey<Byte> PAID = DataKey.of(Id.of("adapt", "unarmed_second_wind_paid"), DataCodecs.BYTE);
  private static final Id BREATH = Id.minecraft("entity.player.breath");
  private static final Set<ToIntBiFunction<PlayerRef, LivingRef>> AMPLIFIER_BONUSES = ConcurrentHashMap.newKeySet();
  private final Cooldowns secondWindCooldown = cooldowns();

  public UnarmedSecondWind() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("cooked_beef"));
    setInterval(4960);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_second_wind_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond"))
            .key("challenge_unarmed_second_wind_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_second_wind_100", "unarmed.second-wind.second-winds", 100, 400);
    registerMilestone("challenge_unarmed_second_wind_1k", "unarmed.second-wind.second-winds", 1000, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getFoodRestore(level), 1);
    statLore(v, Format.duration(getRegenDurationTicks(level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (victim instanceof PlayerRef) {
      return;
    }

    PlayerRef p = directPlayerKiller(e);
    if (p == null) {
      return;
    }

    if (isProtectedFriendly(p, victim)) {
      return;
    }

    if (!UnarmedHands.bare(p)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    if (masterworked(p)) {
      extendCombo(p, getConfig().masterworkComboExtensionMillis);
    }

    if (!secondWindCooldown.isReady(p.uuid(), getConfig().cooldownMillis) || !claim(victim)) {
      return;
    }

    secondWindCooldown.mark(p.uuid(), getConfig().cooldownMillis);
    wind(p, level, bonusAmplifier(p, victim));
  }

  /** Runs the second wind for the player now, on its own cooldown; false without this adaptation or when it is not ready. */
  public boolean secondWind(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0 || !secondWindCooldown.isReady(p.uuid(), getConfig().cooldownMillis)) {
      return false;
    }
    secondWindCooldown.mark(p.uuid(), getConfig().cooldownMillis);
    wind(p, level, 0);
    return true;
  }

  /** Adds the amplifier levels {@code bonus} returns for a kill to the Regeneration that kill's second wind grants. */
  public static Subscription bonusAmplifier(ToIntBiFunction<PlayerRef, LivingRef> bonus) {
    AMPLIFIER_BONUSES.add(bonus);
    return () -> AMPLIFIER_BONUSES.remove(bonus);
  }

  private static int bonusAmplifier(PlayerRef p, LivingRef victim) {
    int extra = 0;
    for (ToIntBiFunction<PlayerRef, LivingRef> bonus : AMPLIFIER_BONUSES) {
      extra += Math.max(0, bonus.applyAsInt(p, victim));
    }
    return extra;
  }

  private void wind(PlayerRef p, int level, int extraAmplifier) {
    restore(p, getFoodRestore(level), getConfig().saturationRestore, getRegenDurationTicks(level),
        getConfig().regenAmplifier + extraAmplifier);
    playBloom(p);
    xp(p, getConfig().xpPerSecondWind, "second-wind");
    addStat(p, "unarmed.second-wind.second-winds", 1);
  }

  /** Holds the player's live Combo Chain open {@code extensionMillis} past its usual window, on the player's thread. */
  private static void extendCombo(PlayerRef p, long extensionMillis) {
    AdaptApi.scheduler().runEntity(p, () -> {
      UnarmedComboChain chain = UnarmedComboChain.learned(p);
      if (chain != null) {
        chain.extend(p, extensionMillis);
      }
    });
  }

  private void playBloom(PlayerRef p) {
    Fx.cue(this, p.location(), FxCue.of(UnarmedDeclarations.cue("second_wind")), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.chord(BREATH, 0.6F, 0.85F, Sounds.ENTITY_GENERIC_EAT, 0.4F, 1.2F)
            .particle(Particles.HEART, 2, 0D, 1.3D, 0D, 0.2D, 0D)
            .ring(Particles.CLOUD, 0.6D, 8, 0.05D));
  }

  private int getFoodRestore(int level) {
    return Math.max(1, (int) Math.round(getConfig().foodRestoreBase + (getLevelPercent(level) * getConfig().foodRestoreFactor)));
  }

  private int getRegenDurationTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().regenDurationTicksBase + (getLevelPercent(level) * getConfig().regenDurationTicksFactor)));
  }

  /** The second wind on the player's thread: food and saturation back, then a regeneration burst. */
  public static void restore(PlayerRef p, int food, double saturation, int regenTicks, int regenAmplifier) {
    AdaptApi.scheduler().runEntity(p, () -> {
      if (!p.isOnline() || p.isDead()) {
        return;
      }
      p.setFoodLevel(Math.min(20, p.foodLevel() + food));
      p.setSaturation((float) Math.min(p.foodLevel(), p.saturation() + saturation));
      p.addEffect(EffectInstance.of(REGENERATION, regenTicks, regenAmplifier));
    });
  }

  /** Marks {@code victim}'s death as paid by a second wind; false when one already paid for it. */
  public static boolean claim(LivingRef victim) {
    if (victim.data().has(PAID)) {
      return false;
    }
    victim.data().set(PAID, (byte) 1);
    return true;
  }

  public static PlayerRef directPlayerKiller(EntityDeathEvent event) {
    EntityRef causing = event.causingEntity();
    EntityRef direct = event.directDamager();
    return causing instanceof PlayerRef player && direct != null && direct.uuid().equals(player.uuid()) ? player : null;
  }


  @ConfigDescription("Bare-hand kills restore hunger and grant a short regeneration burst.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base hunger points restored per bare-hand kill.", impact = "Higher values restore more food per kill.")
    double foodRestoreBase = 1;
    @ConfigDoc(value = "Additional hunger points restored at max level.", impact = "Higher values restore more food per kill as levels increase.")
    double foodRestoreFactor = 4;
    @ConfigDoc(value = "Saturation restored per bare-hand kill.", impact = "Higher values keep the hunger bar full for longer.")
    double saturationRestore = 1.5;
    @ConfigDoc(value = "Base regeneration duration in ticks per bare-hand kill.", impact = "Higher values keep the regen burst active longer.")
    double regenDurationTicksBase = 40;
    @ConfigDoc(value = "Additional regeneration duration ticks granted at max level.", impact = "Higher values keep the regen burst active longer as levels increase.")
    double regenDurationTicksFactor = 80;
    @ConfigDoc(value = "Regeneration amplifier applied by the burst.", impact = "Higher values heal faster during the burst.")
    int regenAmplifier = 0;
    @ConfigDoc(value = "Cooldown in milliseconds between second wind triggers.", impact = "Higher values prevent rapid kill-chains from spamming the heal.")
    long cooldownMillis = 3000;
    @ConfigDoc(value = "XP granted per second wind trigger.", impact = "Higher values speed up unarmed skill progression from kills.")
    double xpPerSecondWind = 18;
    @ConfigDoc(value = "Masterwork: milliseconds a bare-hand kill holds the Combo Chain window open past its usual length, until the next hit.", impact = "Higher values give more time to reach the next target without losing the combo.")
    long masterworkComboExtensionMillis = 2000;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
