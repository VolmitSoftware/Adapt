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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class NetherGhastWard extends SimpleAdaptation<NetherGhastWard.Config> {
  public static final Id ID = Id.adapt("nether/ghast_ward");
  private static final Id WITHER_SKELETON = Id.minecraft("wither_skeleton");
  private static final Rgb SOUL_LIGHT = new Rgb(70, 210, 220);
  /** Fireproof: crust patches drawn for the snuffed fire of one blast. */
  private static final int SNUFF_MARKS = 6;


  /** Fireproof: until when the blast of the fireball each player's ward last took still counts. */
  private final Map<UUID, Long> fireballs = playerState();
  /** Fireproof: the warded fireballs, by fireball, whose blast fire is put out until their window ends. */
  private final Map<UUID, Snuffing> snuffing = new ConcurrentHashMap<>();

  public NetherGhastWard() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ghast_tear"));
    setInterval(2000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ghast_tear"))
        .key("challenge_nether_ghast_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_nether_ghast_500", "nether.ghast-ward.damage-reduced", 500, 400);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getGhastProjectileReduction(level), 0), 1);
    statLore(v, Format.pc(getExplosionReduction(level), 0), 2);
    statLore(v, Format.pc(getWitherSkeletonReduction(level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      EntityRef damager = e.damager();
      if (NetherBlastWard.isGhastFireball(damager) || (NetherBlastWard.isBlazeFireball(damager) && masterworked(p))) {
        double removed = NetherBlastWard.absorbFireball(this, p, e, getGhastProjectileReduction(level),
            Fireproof.fireTicks(this, p, getMaxFireTicks(level)));
        if (mastery(p, Fireproof.ID)) {
          long until = System.currentTimeMillis() + Math.max(0L, getConfig().fireproofBlastWindowMillis);
          fireballs.put(p.uuid(), until);
          snuffing.put(damager.uuid(), new Snuffing(until, new AtomicInteger()));
        }
        xp(p, removed * getConfig().xpPerMitigatedDamage);
        int reduced = (int) Math.round(removed);
        if (reduced > 0) {
          addStat(p, "nether.ghast-ward.damage-reduced", reduced);
        }
        return;
      }

      if (damager.has(EntityTrait.ARROW) && NetherBlastWard.shooterIs(damager, WITHER_SKELETON)) {
        double before = e.damage();
        e.setDamage(Math.max(0, e.damage() * (1D - getWitherSkeletonReduction(level))));
        xp(p, (before - e.damage()) * getConfig().xpPerMitigatedDamage);
        int reduced = (int) Math.round(before - e.damage());
        if (reduced > 0) {
          addStat(p, "nether.ghast-ward.damage-reduced", reduced);
        }
        Vec3 from = damager.location().position().subtract(p.location().position());
        cue(p.location().add(0D, 1.0D, 0D), new FxCue(NetherDeclarations.Cues.SOUL_DOME, FxArgs.builder()
                .vector("from", from).number("reduction", getWitherSkeletonReduction(level)).flag("deflect", true).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
                .burst(Particles.CRIT, 6, 0.3D)
                .particle(Particles.SOUL, 2, 0D, 0.2D, 0D, 0.2D, 0.0D)
                .sound(Sounds.ITEM_SHIELD_BLOCK, 0.35F, 1.5F));
      }
    });
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    if (e instanceof EntityDamageByEntityEvent byEntity && NetherBlastWard.isGhastFireball(byEntity.damager())) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      if (!NetherBlastWard.isExplosion(e.cause())) {
        return;
      }

      double removed = NetherBlastWard.absorbBlast(this, p, e, getExplosionReduction(getActiveLevel(p)));
      xp(p, removed * getConfig().xpPerMitigatedDamage);
      int reduced = (int) Math.round(removed);
      if (reduced > 0) {
        addStat(p, "nether.ghast-ward.damage-reduced", reduced);
      }
    });
  }

  /** Fireproof: the blast of a fireball the ward just took throws the player less far. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || e.cause() != EntityKnockbackEvent.Cause.EXPLOSION) {
      return;
    }
    Long until = fireballs.get(p.uuid());
    if (until != null && until >= System.currentTimeMillis() && mastery(p, Fireproof.ID)) {
      e.setKnockback(e.knockback().multiply(fireproofKnockbackFactor()));
    }
  }

  /** Fireproof: the fire a warded fireball's blast lights is put out as it starts, with a cooling crust where it stood. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockIgniteEvent e) {
    EntityRef igniter = e.igniter();
    if (snuffing.isEmpty() || igniter == null
        || (e.cause() != BlockIgniteEvent.Cause.EXPLOSION && e.cause() != BlockIgniteEvent.Cause.FIREBALL)) {
      return;
    }
    Snuffing blast = snuffing.get(igniter.uuid());
    if (blast == null || blast.until() < System.currentTimeMillis()) {
      return;
    }
    e.setCancelled(true);
    int snuffed = blast.count().getAndIncrement();
    if (snuffed < SNUFF_MARKS) {
      boolean hiss = snuffed == 0;
      Fx.cue(this, e.block().location().add(0.5D, 0.02D, 0.5D), new FxCue(NetherDeclarations.Cues.FIRE_SNUFFED, FxArgs.builder().flag("sound", hiss).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, null, (FxEmitter fx) -> {
            fx.particle(Particles.SMOKE, 2, 0D, 0.2D, 0D, 0.15D, 0.02D);
            if (hiss) {
              fx.sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.5F, 1.0F);
            }
          });
    }
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    snuffing.values().removeIf((Snuffing blast) -> blast.until() < now);
  }

  private record Snuffing(long until, AtomicInteger count) {
  }

  /** Fireproof: the share of a warded fireball's knockback that is left. */
  public double fireproofKnockbackFactor() {
    return Math.max(0D, Math.min(1D, getConfig().fireproofKnockbackFactor));
  }

  public double getGhastProjectileReduction(int level) {
    return Math.min(getConfig().maxGhastProjectileReduction, getConfig().ghastProjectileReductionBase + (getLevelPercent(level) * getConfig().ghastProjectileReductionFactor));
  }

  public double getExplosionReduction(int level) {
    return Math.min(getConfig().maxExplosionReduction, getConfig().explosionReductionBase + (getLevelPercent(level) * getConfig().explosionReductionFactor));
  }

  private double getWitherSkeletonReduction(int level) {
    return Math.min(getConfig().maxWitherSkeletonReduction, getConfig().witherSkeletonReductionBase + (getLevelPercent(level) * getConfig().witherSkeletonReductionFactor));
  }

  private int getMaxFireTicks(int level) {
    return Math.max(0, (int) Math.round(getConfig().maxFireTicksBase - (getLevelPercent(level) * getConfig().maxFireTicksFactor)));
  }


  static void fireballFx(Adaptation<?> owner, PlayerRef p, EntityRef fireball, double reduction, boolean doused) {
    Vec3 rel = p.location().position().subtract(fireball.location().position());
    FxCue cue = new FxCue(NetherDeclarations.Cues.SOUL_DOME, FxArgs.builder()
        .vector("from", rel.multiply(-1D)).number("reduction", reduction).flag("doused", doused).build());
    Fx.cue(owner, p.location().add(0D, 1.0D, 0D), cue, FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      Looks.shellRig(owner, p.location().add(0D, 1.0D, 0D), 1.2D, true, 10, SOUL_LIGHT, FxKind.AESTHETIC, p);
      FxEmitter emit = fx
          .burst(Particles.CRIT, 4, 0.3D)
          .chord(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.1F, Sounds.ENTITY_WITHER_HURT, 0.3F, 1.6F);
      if (doused) {
        emit.particle(Particles.SMOKE, 3, 0D, 0D, 0D, 0.2D, 0.0D);
      }
    });
  }

  static void blastFx(Adaptation<?> owner, PlayerRef p, double reduction) {
    double domeRadius = 0.9D + (reduction * 0.8D);
    FxCue cue = new FxCue(NetherDeclarations.Cues.SOUL_DOME, FxArgs.builder()
        .number("reduction", reduction).number("radius", domeRadius).flag("blast", true).build());
    Fx.cue(owner, p.location().add(0D, 1.0D, 0D), cue, FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      Looks.shellRig(owner, p.location().add(0D, 1.0D, 0D), domeRadius, true, 12, SOUL_LIGHT, FxKind.AESTHETIC, p);
      fx.chord(Sounds.BLOCK_BEACON_DEACTIVATE, 0.4F, 1.4F, Sounds.ENTITY_GENERIC_EXPLODE, 0.25F, 0.6F);
    });

  }

  @ConfigDescription("Cuts damage from ghast fireballs, explosions and the arrows of bow-carrying wither skeletons.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Ghast Projectile Reduction Base for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double ghastProjectileReductionBase = 0.14;
    @ConfigDoc(value = "Controls Ghast Projectile Reduction Factor for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double ghastProjectileReductionFactor = 0.54;
    @ConfigDoc(value = "Controls Max Ghast Projectile Reduction for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxGhastProjectileReduction = 0.8;
    @ConfigDoc(value = "Controls Explosion Reduction Base for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double explosionReductionBase = 0.08;
    @ConfigDoc(value = "Controls Explosion Reduction Factor for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double explosionReductionFactor = 0.42;
    @ConfigDoc(value = "Controls Max Explosion Reduction for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxExplosionReduction = 0.65;
    @ConfigDoc(value = "Fireproof Mastery: share of a warded fireball's knockback that is left; 0.5 is half.", impact = "Lower values throw you less far when a fireball lands.")
    double fireproofKnockbackFactor = 0.5;
    @ConfigDoc(value = "Fireproof Mastery: milliseconds after a warded fireball hit during which its blast knockback is cut and the fire it lights is put out.", impact = "Higher values still catch a blast that arrives late.")
    long fireproofBlastWindowMillis = 500;
    @ConfigDoc(value = "Controls Wither Skeleton Reduction Base for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double witherSkeletonReductionBase = 0.1;
    @ConfigDoc(value = "Controls Wither Skeleton Reduction Factor for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double witherSkeletonReductionFactor = 0.4;
    @ConfigDoc(value = "Controls Max Wither Skeleton Reduction for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxWitherSkeletonReduction = 0.55;
    @ConfigDoc(value = "Controls Max Fire Ticks Base for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxFireTicksBase = 80;
    @ConfigDoc(value = "Controls Max Fire Ticks Factor for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxFireTicksFactor = 70;
    @ConfigDoc(value = "Controls Xp Per Mitigated Damage for the Nether Ghast Ward adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerMitigatedDamage = 4.2;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 6;
      initialCost = 2;
    }
  }
}
