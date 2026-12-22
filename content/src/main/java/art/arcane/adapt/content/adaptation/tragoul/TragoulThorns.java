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

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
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
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.UUID;

public class TragoulThorns extends SimpleAdaptation<TragoulThorns.Config> {
  public static final Id ID = Id.adapt("tragoul/thorns");
  private static final Rgb THORN_CRIMSON = new Rgb(140, 10, 10);
  private static final Rgb THORN_LETHAL = new Rgb(120, 0, 0);
  private static final long REFLECT_COOLDOWN_MILLIS = 1500L;
  private final Cooldowns cooldowns = cooldowns();
  /** Masterwork keys the reflection wait on each attacker, so every mob in a crowd is hit back. */
  private final Cooldowns attackerCooldowns = cooldowns();
  private final Cooldowns allyCooldowns = cooldowns();
  private final TragoulReflection reflection = new TragoulReflection(this,
      (PlayerRef owner, double dealt, boolean killed) -> {
        addStat(owner, "tragoul.thorns.damage-reflected", dealt);
        if (killed) {
          grantOnce(owner, "challenge_tragoul_thorns_kill");
        }
      });

  public TragoulThorns() {
    super(ID);
    registerConfiguration(TragoulThorns.Config.class);
    setIcon(Id.minecraft("cactus"));
    setInterval(25000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("cactus"))
        .key("challenge_tragoul_thorns_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("iron_chestplate"))
            .key("challenge_tragoul_thorns_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_tragoul_thorns_500", "tragoul.thorns.damage-reflected", 500, 400);
    registerMilestone("challenge_tragoul_thorns_5k", "tragoul.thorns.damage-reflected", 5000, 1500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("cactus"))
        .key("challenge_tragoul_thorns_kill")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TragoulPreferences.PASSIVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().damageMultiplierPerLevel * level, 2), 1);
  }

  @Handle
  public void on(EntityDamageByEntityEvent e) {
    if (TragoulReactiveDamage.isActive()) {
      return;
    }
    if (e.entity() instanceof PlayerRef p) {
      withAdaptedPlayer(p, e, () -> {
        int level = getActiveLevel(p);
        if (level <= 0) {
          return;
        }

        LivingRef attacker = TragoulReflection.attacker(e.damager());
        if (masterworked(p)) {
          if (attacker == null || !attackerCooldowns.isReady(attacker.uuid(), REFLECT_COOLDOWN_MILLIS)) {
            return;
          }
          attackerCooldowns.mark(attacker.uuid());
        } else {
          UUID id = p.uuid();
          if (!cooldowns.isReady(id, REFLECT_COOLDOWN_MILLIS) || attacker == null) {
            return;
          }
          cooldowns.mark(id, REFLECT_COOLDOWN_MILLIS);
        }
        reflection.reflect(p, attacker, getConfig().damageMultiplierPerLevel * level,
            getConfig().ignorePassiveMobs || preferenceEnabled(p, TragoulPreferences.PASSIVE));
      });
    }
  }

  /**
   * Reflects the owner's Thorns onto {@code attacker} for a hit it landed on someone else, such as a golem: the Thorns
   * damage at their level, at most {@code damage}, once per attacker per wait. Returns the damage sent back, 0 when
   * nothing was; it lands on the attacker's thread afterwards. Call on the owner's thread.
   */
  public double reflect(PlayerRef owner, LivingRef attacker, double damage) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !(damage > 0D) || owner.uuid().equals(attacker.uuid())
        || !allyCooldowns.isReady(attacker.uuid(), REFLECT_COOLDOWN_MILLIS)) {
      return 0D;
    }
    double reflected = Math.min(damage, getConfig().damageMultiplierPerLevel * level);
    if (!(reflected > 0D)) {
      return 0D;
    }
    allyCooldowns.mark(attacker.uuid());
    reflection.reflect(owner, attacker, reflected,
        getConfig().ignorePassiveMobs || preferenceEnabled(owner, TragoulPreferences.PASSIVE));
    return reflected;
  }

  @Override
  public void onTick() {
    attackerCooldowns.clearExpired(REFLECT_COOLDOWN_MILLIS);
    allyCooldowns.clearExpired(REFLECT_COOLDOWN_MILLIS);
  }

  static void reflectFx(Adaptation<?> owner, LivingRef attacker, PlayerRef cause) {
    TragoulCues.play(owner, attacker, TragOulDeclarations.CUE_THORNS, thornArgs(cause, attacker, false), FxPriority.COMBAT, cause,
        (FxEmitter fx) -> {
          ElementLooks.spikesRig(owner, attacker.location(), ElementLooks.Spike.BONE, 0.55D, 0.7D, true, 8, FxKind.AESTHETIC, cause);
          fx.dustBurst(THORN_CRIMSON, 4, 0.4D, 1.0F)
              .chord(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.5F, 1.4F, Sounds.ENTITY_ARROW_HIT, 0.4F, 0.8F);
        });

  }

  static void lethalFx(Adaptation<?> owner, LivingRef attacker, PlayerRef cause) {
    TragoulCues.play(owner, attacker, TragOulDeclarations.CUE_THORNS, thornArgs(cause, attacker, true), FxPriority.COMBAT, cause,
        (FxEmitter fx) -> fx
            .particle(Particles.DAMAGE_INDICATOR, 6, 0, 1.0D, 0, 0.3D, 0.05D)
            .dustBurst(THORN_LETHAL, 10, 0.4D, 1.0F)
            .chord(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.7F, 0.7F, Sounds.BLOCK_BONE_BLOCK_BREAK, 0.5F, 1.2F));
  }

  /** The spikes punch out of the defender's chest toward the attacker. */
  public static FxArgs thornArgs(PlayerRef defender, LivingRef attacker, boolean lethal) {
    return TragoulCues.toward(attacker.location(), defender.location().add(0, 1.2D, 0))
        .vector("from", defender.location().add(0, 1.2D, 0).position())
        .entity("defender", defender.uuid())
        .flag("lethal", lethal)
        .number("h", attacker.height())
        .build();
  }

  @ConfigDescription("Reflect damage back to your attacker.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from reflected damage, including inherited servant thorns.", impact = "When enabled, neutral species remain protected even when provoked; player targeting is unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Controls Damage Multiplier Per Level for the Tragoul Thorns adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageMultiplierPerLevel = 1.75;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
