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

package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

public class NetherMagmaSkin extends SimpleAdaptation<NetherMagmaSkin.Config> {
  public static final Id ID = Id.adapt("nether/magma_skin");
  public static final PlayerPreference<CommonPreferences.Toggle> RETALIATION = CommonPreferences.toggle("retaliation", Text.key("adapt.nethermagmaskin.preferences.preference_retaliation"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> OWN_FIRE = CommonPreferences.toggle("own-fire", Text.key("adapt.nethermagmaskin.preferences.preference_own_fire"), CommonPreferences.Toggle.ON);

  private static final Map<UUID, Integer> MAGMA_PULSES = new ConcurrentHashMap<>();
  private static final List<BiConsumer<PlayerRef, LivingRef>> IGNITES = new CopyOnWriteArrayList<>();

  public NetherMagmaSkin() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("magma_cream"));
    setInterval(2000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("magma_cream"))
        .key("challenge_nether_magma_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("magma_block"))
            .key("challenge_nether_magma_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_magma_100", "nether.magma-skin.attackers-ignited", 100, 300);
    registerMilestone("challenge_nether_magma_2500", "nether.magma-skin.attackers-ignited", 2500, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RETALIATION, OWN_FIRE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getReflectFireTicks(level) * 50D, 1), 1);
    statLore(v, TextFormat.RED, "+ ", Format.f(getBonusDamage(level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void onDefend(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      if ((p.fireTicks() <= 0 && !masterworked(p)) || !preferenceEnabled(p, RETALIATION)) {
        return;
      }
      int level = getActiveLevel(p);
      if (!NetherMagmaRetort.ignite(this, p, e, getReflectFireTicks(level))) {
        return;
      }

      addStat(p, "nether.magma-skin.attackers-ignited", 1);
      xp(p, getConfig().xpOnReflect);
      if (e.damager() instanceof LivingRef attacker) {
        NetherBurn.markIgnited(attacker, p);
        for (BiConsumer<PlayerRef, LivingRef> listener : IGNITES) {
          listener.accept(p, attacker);
        }
      }
    });
  }

  /** Calls {@code listener} with the player and the attacker each time Magma Skin sets a melee attacker alight. */
  public static Subscription onIgnite(BiConsumer<PlayerRef, LivingRef> listener) {
    IGNITES.add(listener);
    return () -> IGNITES.remove(listener);
  }

  @Handle(priority = EventPriority.HIGH)
  public void onAttack(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target) || AbilityDamage.fixed(e)) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      if (p.fireTicks() <= 0) {
        return;
      }
      if (!NetherMagmaRetort.isMelee(e.cause())) {
        return;
      }
      if (!canDamageTarget(p, target)) {
        return;
      }

      int level = getActiveLevel(p);
      double bonus = getBonusDamage(level);
      if (bonus <= 0D) {
        return;
      }

      e.setDamage(e.damage() + bonus);
      int fire = getBonusFireTicks(level);
      if (preferenceEnabled(p, OWN_FIRE)) {
        AdaptApi.scheduler().runEntity(target, () -> target.setFireTicks(Math.max(target.fireTicks(), fire)));
      }
      xp(p, bonus * getConfig().xpPerBonusDamage);
      showMagma(p, true);
      cue(target.location().add(0D, 0.8D, 0D), new FxCue(NetherDeclarations.Cues.MAGMA_BRAND, FxArgs.builder()
              .vector("from", p.location().add(0D, 1.0D, 0D).position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
          (FxEmitter fallback) -> fallback
              .burst(Particles.FLAME, 5, 0.3D)
              .particle(Particles.SOUL_FIRE_FLAME, 2, 0D, 0.2D, 0D, 0.2D, 0.0D)
              .sound(Sounds.ENTITY_BLAZE_HURT, 0.35F, 1.5F));
    });
  }

  int getReflectFireTicks(int level) {
    return reflectFireTicks(getLevelPercent(level), getConfig().reflectFireTicksBase, getConfig().reflectFireTicksFactor);
  }

  public double getBonusDamage(int level) {
    return bonusDamage(getLevelPercent(level), getConfig().bonusDamageBase, getConfig().bonusDamageFactor);
  }

  public int getBonusFireTicks(int level) {
    return reflectFireTicks(getLevelPercent(level), getConfig().bonusFireTicksBase, getConfig().bonusFireTicksFactor);
  }

  static int reflectFireTicks(double levelPercent, double base, double factor) {
    return Math.max(0, (int) Math.round(base + (levelPercent * factor)));
  }

  static double bonusDamage(double levelPercent, double base, double factor) {
    return base + (levelPercent * factor);
  }


  static void retortFx(Adaptation<?> owner, PlayerRef p, LivingRef attacker) {
    showMagma(p, true);
    FxCue cue = new FxCue(NetherDeclarations.Cues.MAGMA_SPATTER, FxArgs.builder().entity("to", attacker.uuid()).build());
    Fx.cue(owner, p.location().add(0D, 1.0D, 0D), cue, FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .burst(Particles.FLAME, 6, 0.35D)
        .particle(Particles.LAVA, 2, 0D, 0.3D, 0D, 0.2D, 0.0D)
        .chord(Sounds.ENTITY_BLAZE_SHOOT, 0.4F, 1.3F, Sounds.BLOCK_FIRE_AMBIENT, 0.3F, 1.0F));
  }

  /**
   * The magma layer cracked across a burning player's skin and armor for as long as they burn, its seams pulsing on a
   * retaliation; nothing where layers are not drawn.
   */
  public static void showMagma(PlayerRef p, boolean pulse) {
    if (!LayerPort.current().available() || p.fireTicks() <= 0) {
      return;
    }
    int pulses = MAGMA_PULSES.merge(p.uuid(), pulse ? 1 : 0, Integer::sum);
    LayerPort.current().show(p, LayerSpec.of(NetherDeclarations.Layers.MAGMA).value(pulses)
        .forTicks(Math.max(20, p.fireTicks())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onBurn(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && NetherBlazeLeech.isFireDamage(e) && LayerPort.current().available()
        && getActiveLevel(p) > 0) {
      showMagma(p, false);
    }
  }

  @ConfigDescription("While burning, melee attackers catch fire and your own strikes deal bonus fire damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Reflect Fire Ticks Base for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reflectFireTicksBase = 40;
    @ConfigDoc(value = "Controls Reflect Fire Ticks Factor for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reflectFireTicksFactor = 60;
    @ConfigDoc(value = "Controls Bonus Damage Base for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDamageBase = 0.5;
    @ConfigDoc(value = "Controls Bonus Damage Factor for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDamageFactor = 2.5;
    @ConfigDoc(value = "Controls Bonus Fire Ticks Base for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusFireTicksBase = 40;
    @ConfigDoc(value = "Controls Bonus Fire Ticks Factor for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusFireTicksFactor = 40;
    @ConfigDoc(value = "Controls Xp On Reflect for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnReflect = 6;
    @ConfigDoc(value = "Controls Xp Per Bonus Damage for the Nether Magma Skin adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBonusDamage = 3;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
