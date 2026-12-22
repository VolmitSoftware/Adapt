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

package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TamingLastBreath extends SimpleAdaptation<TamingLastBreath.Config> {
  public static final Id ID = Id.adapt("tame/last_breath");
  private static final Map<UUID, Long> SAVING = new ConcurrentHashMap<>();
  private final TameLastStand lastStand = new TameLastStand(this, cooldowns(),
      (PlayerRef owner, EntityRef attacker) -> {
        if (MobOrigin.realAttacker(getSkill(), owner, attacker)) {
          addStat(owner, "taming.last-breath.saves", 1);
          xp(owner, getConfig().xpPerSave);
        }
      });

  /** True while Last Breath, on its own or through Blood Bond, holds {@code pet} in the window after a save. */
  public static boolean saving(EntityRef pet) {
    Long until = SAVING.get(pet.uuid());
    if (until == null) {
      return false;
    }
    if (until <= System.currentTimeMillis()) {
      SAVING.remove(pet.uuid(), until);
      return false;
    }
    return true;
  }

  /** Records that a save holds {@code pet} for {@code ticks}; called by every adaptation that runs Last Breath. */
  public static void holdSaving(EntityRef pet, int ticks) {
    long now = System.currentTimeMillis();
    SAVING.values().removeIf((Long until) -> until <= now);
    SAVING.put(pet.uuid(), now + (Math.max(0, ticks) * 50L));
  }

  public static long cooldownMillis(double levelPercent, double base, double factor, double min) {
    return (long) Math.max(min, base - (levelPercent * factor));
  }

  public TamingLastBreath() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.taming.last_breath");
    setIcon(Id.minecraft("totem_of_undying"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("totem_of_undying"))
        .key("challenge_taming_lastbreath_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("nether_star"))
            .key("challenge_taming_lastbreath_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_taming_lastbreath_50", "taming.last-breath.saves", 50, 400);
    registerMilestone("challenge_taming_lastbreath_500", "taming.last-breath.saves", 500, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TamingPreferences.PETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getCooldownMillis(level), 1), 1);
    statLore(v, TextFormat.AQUA, "* ", Format.duration(getInvulnTicks() * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    lastStand.reshow(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    lastStand.reshow(e.player());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void onProtectedWindow(EntityDamageEvent e) {
    lastStand.guard(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    LivingRef saved = lastStand.save(e, this::getCooldownMillis, getInvulnTicks());
    if (saved != null) {
      holdSaving(saved, getInvulnTicks());
    }
    UUID ownerId = saved == null ? null : saved.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner != null && masterworked(owner)) {
      TamePackBuff.apply(this, saved, getConfig().masterworkRegenerationAmplifier, getConfig().masterworkRegenerationTicks,
          false, true);
    }
  }

  private long getCooldownMillis(int level) {
    return cooldownMillis(getLevelPercent(level), getConfig().cooldownMillisBase, getConfig().cooldownMillisFactor, getConfig().minCooldownMillis);
  }

  private int getInvulnTicks() {
    return Math.max(10, getConfig().invulnTicks);
  }


  static void saveFx(Adaptation<?> owner, PlayerRef p, LivingRef pet) {
    GuardFx.cue(owner, pet.location().add(0, 1, 0), TamingDeclarations.CUE_TOTEM, FxArgs.EMPTY, FxPriority.COMBAT, p,
        (FxEmitter emitter) -> emitter
            .particle(Particles.TOTEM, 5, 0, 0.24, 0, 0.16, 0.035)
            .chord(Sounds.ITEM_TOTEM_USE, 0.7F, 1.2F, Sounds.ENTITY_WOLF_WHINE, 0.6F, 1.4F));
  }

  static void arrivalFx(Adaptation<?> owner, @Nullable PlayerRef p, Loc destination) {
    GuardFx.cue(owner, destination, TamingDeclarations.CUE_RECALL, FxArgs.builder().flag("arrive", true).build(),
        FxPriority.TRANSITION, p, (FxEmitter emitter) -> {
          NatureLooks.pawsRig(owner, destination, 0.3D, 1.0D, 16, FxKind.AESTHETIC, p);
          emitter.particle(Particles.VILLAGER_HAPPY, 4, 0, 0.5D, 0, 0.4D, 0)
              .chord(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.4F, Sounds.ENTITY_WOLF_PANT, 0.6F, 1.3F);
        });
  }

  @ConfigDescription("On a lethal hit a pet drops to 1 HP, is briefly invulnerable, and recalls to your side.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base per-pet cooldown in milliseconds before Last Breath can save the same pet again.", impact = "Higher values make the safety net rarer; leveling lowers this value.")
    double cooldownMillisBase = 300000;
    @ConfigDoc(value = "Cooldown milliseconds removed at max level.", impact = "Higher values reduce the per-pet cooldown faster as you level.")
    double cooldownMillisFactor = 180000;
    @ConfigDoc(value = "Minimum per-pet cooldown in milliseconds after level reduction.", impact = "Higher values keep a longer floor on the save cooldown.")
    double minCooldownMillis = 60000;
    @ConfigDoc(value = "Ticks of invulnerability granted to a pet saved by Last Breath.", impact = "Higher values give the pet a longer protected window after being saved.")
    int invulnTicks = 60;
    @ConfigDoc(value = "Xp granted each time Last Breath saves a pet.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerSave = 40;
    @ConfigDoc(value = "Masterwork: ticks of Regeneration a pet gets when Last Breath saves it.", impact = "Higher values heal the saved pet for longer after its shield ends.")
    int masterworkRegenerationTicks = 100;
    @ConfigDoc(value = "Masterwork: Regeneration amplifier for a saved pet, where 0 is Regeneration I.", impact = "Higher values heal the saved pet faster.")
    int masterworkRegenerationAmplifier = 1;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
