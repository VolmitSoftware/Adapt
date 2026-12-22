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

package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public class SeaborneBrineSkin extends SimpleAdaptation<SeaborneBrineSkin.Config> {
  public static final Id ID = Id.adapt("seaborne/brine_skin");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPLASH_SOUND = Id.minecraft("entity.generic.splash");
  /** Blows that show the brine film: something struck the skin. Falls show foam; every other cause shows nothing. */
  private static final Set<DamageCause> STRUCK = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE, DamageCause.THORNS, DamageCause.ENTITY_EXPLOSION, DamageCause.BLOCK_EXPLOSION,
      DamageCause.SONIC_BOOM, DamageCause.CONTACT, DamageCause.FALLING_BLOCK);
  private final Map<UUID, Long> wetUntil = playerState();
  private final Map<UUID, Long> wetAt = playerState();
  private final Cooldowns wetFx = cooldowns();
  private final Cooldowns reductionFx = cooldowns();

  public SeaborneBrineSkin() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.seaborn.brine_skin");
    setIcon(Id.minecraft("kelp"));
    setInterval(2000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("kelp"))
        .key("challenge_seaborne_brine_72k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_seaborne_brine_72k", "seaborne.brine-skin.wet-ticks", 72000, 400);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getRegenAmplifier(level) + 1, 1);
    statLore(v, Format.pc(getDamageReduction(level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile adaptPlayer : learnedCandidates(now)) {
      PlayerRef player = adaptPlayer.player();
      withPlayerThread(player, () -> {
        UUID id = player.uuid();
        if (!player.isOnline()) {
          return;
        }

        int level = getActiveLevel(player);
        if (level <= 0) {
          wetUntil.remove(id);
          wetAt.remove(id);
          return;
        }

        long at = System.currentTimeMillis();
        if (!SeaborneWet.isWet(player)) {
          if (Tideguard.lingers(this, player, wetAt.get(id), at)) {
            SeaborneWet.refreshRegeneration(player, getRegenAmplifier(level));
          }
          return;
        }

        wetAt.put(id, at);
        wetUntil.put(id, at + getLingerMillis(level));
        SeaborneWet.refreshRegeneration(player, getRegenAmplifier(level));
        if (masterworked(player) && player.hasEffect(POISON)) {
          player.removeEffect(POISON);
        }
        addStat(player, "seaborne.brine-skin.wet-ticks", getInterval() / 50D);
        if (wetFx.isReady(id, 2000L)) {
          wetFx.mark(id);
          AxeFidelity.cue(this, player, SeaborneDeclarations.Cues.BRINE_SHEEN, FxArgs.EMPTY, FxPriority.AMBIENT,
              FxKind.AESTHETIC, player,
              () -> fx(player.location().add(0D, 1.0D, 0D), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
              .particle(Particles.SPLASH, 3, 0D, 0.4D, 0D, 0.25D, 0.02D)
              .particle(Particles.GLOW, 2, 0D, 0.5D, 0D, 0.2D, 0D));
        }
      });
    }
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    withPlayerThread(p, e, () -> {
      int level = getActiveLevel(p);
      if (level <= 0) {
        return;
      }

      Long until = wetUntil.get(p.uuid());
      boolean lingering = until != null && System.currentTimeMillis() < until;
      if (!SeaborneWet.isWet(p) && !lingering) {
        return;
      }

      e.setDamage(e.damage() * (1D - getDamageReduction(level)));
      FxArgs film = filmArgs(e);
      if (film != null && reductionFx.isReady(p.uuid(), 500L)) {
        reductionFx.mark(p.uuid());
        film(p, film, hitSide(e, p));
      }
    });
  }

  /** The blow's arguments for the brine film, or null for a cause that shows none (drowning, poison, fire and the rest). */
  static @Nullable FxArgs filmArgs(EntityDamageEvent e) {
    DamageCause cause = e.cause();
    if (cause == DamageCause.FALL) {
      return FxArgs.builder().flag("fall", true).build();
    }
    if (!STRUCK.contains(cause)) {
      return null;
    }
    if (e instanceof EntityDamageByEntityEvent byEntity && byEntity.damager() != null) {
      return FxArgs.builder().entity("source", byEntity.damager().uuid()).build();
    }
    if (e instanceof EntityDamageByBlockEvent byBlock && byBlock.damager() != null) {
      return FxArgs.builder().vector("from", byBlock.damager().center().position()).build();
    }
    return null;
  }

  private static @Nullable Vec3 hitSide(EntityDamageEvent e, PlayerRef p) {
    Loc from = null;
    if (e instanceof EntityDamageByEntityEvent byEntity && byEntity.damager() != null) {
      from = byEntity.damager().location();
    } else if (e instanceof EntityDamageByBlockEvent byBlock && byBlock.damager() != null) {
      from = byBlock.damager().center();
    }
    if (from == null) {
      return null;
    }
    Vec3 flat = from.position().subtract(p.location().position()).withY(0D);
    return flat.lengthSquared() < 1.0E-6D ? null : flat.normalize();
  }

  private void film(PlayerRef p, FxArgs args, @Nullable Vec3 side) {
    AtomicBoolean rig = new AtomicBoolean();
    Fx.cue(this, p, new FxCue(SeaborneDeclarations.Cues.BRINE_FILM, args), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          if (rig.compareAndSet(false, true)) {
            ElementLooks.splashRig(this, p.location(), 0.5D, 0.7D, 10, FxKind.AESTHETIC, p);
          }
          if (side != null) {
            fx.particle(Particles.SPLASH, 3, side.x() * 0.3D, 1.0D, side.z() * 0.3D, 0.15D, 0.02D);
          }
          fx.sound(SPLASH_SOUND, 0.35F, 1.3F);
        });
  }

  private int getRegenAmplifier(int level) {
    return regenAmplifier(getLevelPercent(level));
  }

  private double getDamageReduction(int level) {
    return damageReduction(getConfig().damageReductionBase, getConfig().damageReductionFactor, getConfig().maxDamageReduction, getLevelPercent(level));
  }

  private long getLingerMillis(int level) {
    return (long) (Math.max(0D, getConfig().lingerSecondsBase + (getLevelPercent(level) * getConfig().lingerSecondsFactor)) * 1000D);
  }

  static int regenAmplifier(double levelPercent) {
    return Math.max(0, Math.min(2, (int) Math.floor(levelPercent * 3D)));
  }

  static double damageReduction(double base, double factor, double max, double levelPercent) {
    return Math.min(max, base + (levelPercent * factor));
  }

  @ConfigDescription("While wet you slowly regenerate and take reduced damage, and the buff lingers briefly after you dry off.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base damage reduction fraction while wet.", impact = "Higher values reduce more damage at low levels.")
    double damageReductionBase = 0.06;
    @ConfigDoc(value = "Additional damage reduction fraction gained across levels.", impact = "Higher values reduce more damage at higher levels.")
    double damageReductionFactor = 0.14;
    @ConfigDoc(value = "Hard cap on damage reduction fraction.", impact = "Lower values keep the reduction modest even at max level.")
    double maxDamageReduction = 0.25;
    @ConfigDoc(value = "Base seconds the wet buff lingers after drying off.", impact = "Higher values keep protection active longer after leaving water at low levels.")
    double lingerSecondsBase = 3;
    @ConfigDoc(value = "Additional linger seconds gained across levels.", impact = "Higher values keep protection active far longer at higher levels.")
    double lingerSecondsFactor = 4;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
