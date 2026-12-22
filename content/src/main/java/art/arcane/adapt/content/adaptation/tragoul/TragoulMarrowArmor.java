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

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.Map;
import java.util.UUID;

public class TragoulMarrowArmor extends SimpleAdaptation<TragoulMarrowArmor.Config> {
  public static final Id ID = Id.adapt("tragoul/marrow_armor");
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final List<BiConsumer<PlayerRef, EntityDamageEvent>> BONE_LISTENERS = new CopyOnWriteArrayList<>();
  private final Cooldowns cooldowns = cooldowns();
  private final TragoulMarrow marrow = new TragoulMarrow(this, cooldowns());
  private final TragoulReflection thorns = new TragoulReflection(this,
      (PlayerRef owner, double dealt, boolean killed) -> {
      });

  public TragoulMarrowArmor() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bone_meal"));
    setInterval(25000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bone_meal"))
        .key("challenge_tragoul_marrow_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("bone_block"))
            .key("challenge_tragoul_marrow_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_tragoul_marrow_500", "tragoul.marrow-armor.damage-absorbed", 500, 400);
    registerMilestone("challenge_tragoul_marrow_5k", "tragoul.marrow-armor.damage-absorbed", 5000, 1500);
  }

  /** Told, on the player's thread, each time Marrow Armor or Deathless spends a bone to absorb a hit. */
  public static Subscription onBoneSpent(BiConsumer<PlayerRef, EntityDamageEvent> listener) {
    BONE_LISTENERS.add(listener);
    return () -> BONE_LISTENERS.remove(listener);
  }

  static void boneSpent(PlayerRef player, EntityDamageEvent hit) {
    for (BiConsumer<PlayerRef, EntityDamageEvent> listener : BONE_LISTENERS) {
      listener.accept(player, hit);
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TragoulPreferences.BONES);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.tragoul.marrow_armor.lore1").resolve());
    statLore(v, Format.pc(getAbsorbPercent(level), 0), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getInternalCooldownMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    if (e.finalDamage() < getConfig().minDamageToTrigger) {
      return;
    }

    LivingRef attacker = TragoulReactiveDamage.isActive() ? null : TragoulDrain.resolveAttacker(e);
    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      if (level <= 0) {
        return;
      }

      UUID id = p.uuid();
      long cooldownMillis = getInternalCooldownMillis(level);
      if (!cooldowns.isReady(id, cooldownMillis)) {
        return;
      }

      if (marrow.absorb(p, e, HexedHide.fraction(this, p, attacker, getAbsorbPercent(level)), (double absorbed) -> {
        addStat(p, "tragoul.marrow-armor.damage-absorbed", absorbed);
        xp(p, getConfig().xpPerAbsorb);
        if (attacker != null && masterworked(p)) {
          thorns.reflect(p, attacker, absorbed, false);
        }
      })) {
        cooldowns.mark(id, cooldownMillis);
      }
    });
  }

  /** Bone plates regrow on the marrow layer as bones are picked up. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPickupItemEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || !TragoulMarrow.platesShown() || !TragoulMarrow.isBone(e.item().item())
        || getActiveLevel(p) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> marrow.showPlates(p), 1L);
  }

  /** The values the Hexed Hide text names. */
  public Map<String, String> hexedHideValues() {
    return Map.of("factor", Format.f(Math.max(1D, getConfig().masteryHexedHideAbsorbFactor), 1));
  }

  public double getAbsorbPercent(int level) {
    return Math.min(getConfig().maxAbsorbPercent,
        Math.max(0, getConfig().absorbPercentBase + (getLevelPercent(level) * getConfig().absorbPercentFactor)));
  }

  private long getInternalCooldownMillis(int level) {
    return Math.max(500L, (long) Math.round(getConfig().internalCooldownMillisBase - (getLevelPercent(level) * getConfig().internalCooldownMillisFactor)));
  }

  static void noBoneFx(Adaptation<?> owner, PlayerRef p) {
    Fx.cue(owner, p.location().add(0, 1.0, 0), FxCue.of(TragOulDeclarations.CUE_MARROW_EMPTY), FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, p, (FxEmitter fx) -> fx
            .burst(Particles.SMOKE, 1, 0.1)
            .sound(Sounds.BLOCK_BONE_BLOCK_HIT, 0.3F, 0.6F));
  }

  /** Bone shards break off the side of the torso facing {@code attacker}, or the front without one. */
  public static void shieldFx(Adaptation<?> owner, PlayerRef p, @Nullable LivingRef attacker) {
    FxArgs args = FxArgs.EMPTY;
    if (attacker != null) {
      Vec3 toward = attacker.location().position().subtract(p.location().position()).withY(0D);
      if (toward.lengthSquared() > 1.0E-6D) {
        Vec3 unit = toward.normalize();
        args = FxArgs.builder().number("dx", unit.x()).number("dy", 0D).number("dz", unit.z()).build();
      }
    }
    TragoulCues.play(owner, p, TragOulDeclarations.CUE_MARROW_CRACK, args, FxPriority.TRANSITION, p,
        (FxEmitter fx) -> shieldParticles(owner, p, fx));
  }

  private static void shieldParticles(Adaptation<?> owner, PlayerRef p, FxEmitter fx) {
    ParticleSpec boneCrack = Particles.blockCrack(AdaptApi.platform().host().items().blockState(BONE_BLOCK));
    ElementLooks.spikesRig(owner, p.location(), ElementLooks.Spike.BONE, 0.85D, 1.5D, true, 10, FxKind.AESTHETIC, p);
    fx.particle(boneCrack, 4, 0, 1.0, 0, 0.35, 0.05)
        .sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.5F, 0.8F)
        .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 1.1F);
  }

  @ConfigDescription("Consume a bone from your inventory to absorb part of incoming damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Minimum final damage required before a bone is consumed.", impact = "Higher values ignore chip damage and save bones for real hits.")
    double minDamageToTrigger = 2.0;
    @ConfigDoc(value = "Fraction of the hit absorbed before level scaling.", impact = "Higher values absorb more damage per bone.")
    double absorbPercentBase = 0.20;
    @ConfigDoc(value = "Additional absorbed fraction granted at max level.", impact = "Higher values increase level-scaled absorption growth.")
    double absorbPercentFactor = 0.30;
    @ConfigDoc(value = "Hard cap on the absorbed fraction of a hit.", impact = "Prevents full damage immunity at high levels.")
    double maxAbsorbPercent = 0.6;
    @ConfigDoc(value = "Mastery Hexed Hide: what the absorbed share of a hit is multiplied by when the attacker is under the curse.", impact = "Higher values let a bone absorb more of a cursed attacker's hit.")
    double masteryHexedHideAbsorbFactor = 2D;
    @ConfigDoc(value = "Internal cooldown in milliseconds before level scaling.", impact = "Higher values stop damage bursts from draining the bone supply.")
    double internalCooldownMillisBase = 4000;
    @ConfigDoc(value = "Cooldown reduction in milliseconds granted at max level.", impact = "Higher values let high levels absorb hits more often.")
    double internalCooldownMillisFactor = 2000;
    @ConfigDoc(value = "XP granted per absorbed hit.", impact = "Higher values accelerate skill progression from this adaptation.")
    double xpPerAbsorb = 8;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
