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

package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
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
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerVelocityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BlockingShieldWall extends SimpleAdaptation<BlockingShieldWall.Config> {
  public static final Id ID = Id.adapt("blocking/shield_wall");
  private static final double COVER_HEIGHT = 2.5D;
  private static final long WATCH_TICKS = 2L;
  private final Map<UUID, Field> covers = new ConcurrentHashMap<>();
  private final Map<UUID, ShieldLine.Brace> braces = playerState();

  public BlockingShieldWall() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(BlockingShields.SHIELD);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_blocking_shieldwall_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_ingot"))
            .key("challenge_blocking_shieldwall_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_blocking_shieldwall_500", "blocking.shield-wall.damage-shielded", 500, 500);
    registerMilestone("challenge_blocking_shieldwall_5k", "blocking.shield-wall.damage-shielded", 5000, 2000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BlockingPreferences.ALLIES);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getArcDegrees(level), 0), 1);
    statLore(v, Format.pc(getDamageReduction(level), 0), 2);
    statLore(v, Format.f(getRange(level), 1), 3);
  }

  /**
   * Where fields exist, raising the shield opens a cover volume behind it that stops projectiles and is drawn as a
   * translucent arc for allies; it closes when the shield comes down.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !FieldPort.current().available()) {
      return;
    }
    Field open = covers.get(p.uuid());
    if (open != null && open.active()) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || !BlockingShields.held(this, p)) {
      return;
    }
    FxArgs args = FxArgs.builder().id("look", BlockingDeclarations.CUE_COVER).number("arc", getArcDegrees(level))
        .flag("allies", true).build();
    FieldSpec spec = FieldSpec.builder(AdaptIds.EntityStyles.FIELD, getRange(level))
        .shape(FieldSpec.Shape.DOME, COVER_HEIGHT).owner(p).stopsProjectiles().args(args).build();
    FieldPort.current().attach(p, spec).ifPresent((Field field) -> {
      covers.put(p.uuid(), field);
      watch(p, field);
    });
  }

  /**
   * Closes the cover once the shield is no longer raised, the owner died or left, or the field closed on its own. The
   * field never holds its own host, so this runs on the owner rather than from the field's tick.
   */
  private void watch(PlayerRef p, Field field) {
    TaskHandle[] task = new TaskHandle[1];
    Runnable close = () -> {
      field.close();
      covers.remove(p.uuid(), field);
      if (task[0] != null) {
        task[0].cancel();
      }
    };
    task[0] = AdaptApi.scheduler().repeatEntity(p, () -> {
      if (!field.active() || !p.isOnline() || p.isDead() || !p.isHandRaised()
          || !BlockingShields.isShield(p.activeItem())) {
        close.run();
      }
    }, WATCH_TICKS, WATCH_TICKS, close);
  }

  @Override
  public void unregister() {
    covers.values().forEach(Field::close);
    covers.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef ally)) {
      return;
    }

    boolean melee = !(e.damager() instanceof ProjectileRef);
    if (melee && !(e.damager() instanceof LivingRef)) {
      return;
    }

    Vec3 inDir = melee ? Vec3.ZERO : e.damager().velocity();
    if (inDir.lengthSquared() < 1.0E-6) {
      inDir = ally.location().position().subtract(e.damager().location().position());
    }
    if (inDir.lengthSquared() < 1.0E-6) {
      return;
    }
    inDir = inDir.normalize();

    SkillBlocking blocking = getSkill() instanceof SkillBlocking skill ? skill : null;
    double widest = getConfig().rangeBase + getConfig().rangeFactor;
    double scanRadius = blocking == null ? widest : widest * Math.sqrt(blocking.wallAreaMultiplier());
    Loc allyLocation = ally.location();
    PlayerRef bestBlocker = null;
    double bestReduction = 0;
    double minFacing = getConfig().minFacingAlignment;

    for (BlockingCover.Guard guard : BlockingCover.guards(this, ally, scanRadius, false)) {
      PlayerRef blocker = guard.blocker();
      if (melee && !masterworked(blocker)) {
        continue;
      }
      int level = guard.level();
      Vec3 blockerToAlly = allyLocation.position().subtract(blocker.location().position());
      double distance = blockerToAlly.length();
      if (distance < 0.01 || distance > (blocking == null ? getRange(level) : blocking.wallRange(blocker, getRange(level)))) {
        continue;
      }
      blockerToAlly = blockerToAlly.multiply(1.0D / distance);

      if (!BlockingCover.shelters(inDir, blockerToAlly, BlockingCover.arcCos(getArcDegrees(level)))) {
        continue;
      }
      if (blocker.eyeLocation().direction().dot(inDir) > -minFacing) {
        continue;
      }

      double reduction = getDamageReduction(level);
      if (reduction > bestReduction) {
        bestReduction = reduction;
        bestBlocker = blocker;
      }
    }

    if (bestBlocker == null) {
      return;
    }

    double before = e.damage();
    double shielded = before * bestReduction;
    if (shielded <= 0) {
      return;
    }
    e.setDamage(Math.max(0, before - shielded));
    ShieldLine.brace(this, bestBlocker, ally, braces);

    impactCue(ally, bestBlocker);
    PlayerRef blocker = bestBlocker;
    AdaptApi.scheduler().runEntity(blocker, () -> rewardBlocker(blocker, shielded));
  }

  /** Shield Line: knockback from a hit the blocker sheltered is braced as the blocker's Bastion Stance would brace it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerVelocityEvent e) {
    double reduction = ShieldLine.braced(braces, e.player());
    if (reduction > 0D) {
      Vec3 v = e.velocity();
      e.setVelocity(new Vec3(v.x() * (1D - reduction), v.y(), v.z() * (1D - reduction)));
    }
  }

  private void rewardBlocker(PlayerRef blocker, double shielded) {
    if (!blocker.isOnline()) {
      return;
    }
    xp(blocker, shielded * getConfig().xpPerDamageShielded);
    addStat(blocker, "blocking.shield-wall.damage-shielded", shielded);
    Vec3 look = blocker.eyeLocation().direction();
    Loc shield = blocker.eyeLocation().add(look.x() * 0.55D, look.y() * 0.55D, look.z() * 0.55D);
    cue(shield, new FxCue(BlockingDeclarations.CUE_WALL_BRACE, FxArgs.builder().vector("direction", look).build()), FxPriority.COMBAT, FxKind.AESTHETIC, blocker, (FxEmitter fallback) -> {
      GearRigs.pop(this, shield, look, GearRigs.SHIELD, 0.8D, 8, FxKind.AESTHETIC, blocker, GearRigs.FALLBACK);
      fallback.sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.3F);
    });
  }

  private void impactCue(PlayerRef ally, PlayerRef blocker) {
    cue(ally.location().add(0, 1.0D, 0), new FxCue(BlockingDeclarations.CUE_SHELTERED, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, blocker, (FxEmitter fallback) -> fallback
        .burst(Particles.CRIT, 4, 0.2D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.5F, 1.5F));
  }

  private double getRange(int level) {
    return getConfig().rangeBase + (getLevelPercent(level) * getConfig().rangeFactor);
  }

  private double getArcDegrees(int level) {
    return getConfig().arcDegreesBase + (getLevelPercent(level) * getConfig().arcDegreesFactor);
  }

  private double getDamageReduction(int level) {
    return Math.min(getConfig().maxDamageReduction, getConfig().damageReductionBase + (getLevelPercent(level) * getConfig().damageReductionFactor));
  }


  @ConfigDescription("While blocking, allies sheltered behind your shield take reduced projectile damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Range Base for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rangeBase = 3.0;
    @ConfigDoc(value = "Controls Range Factor for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rangeFactor = 4.0;
    @ConfigDoc(value = "Controls Arc Degrees Base for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double arcDegreesBase = 60;
    @ConfigDoc(value = "Controls Arc Degrees Factor for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double arcDegreesFactor = 90;
    @ConfigDoc(value = "Controls Damage Reduction Base for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageReductionBase = 0.18;
    @ConfigDoc(value = "Controls Damage Reduction Factor for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageReductionFactor = 0.5;
    @ConfigDoc(value = "Controls Max Damage Reduction for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxDamageReduction = 0.6;
    @ConfigDoc(value = "Controls Min Facing Alignment for the Blocking Shield Wall adaptation.", impact = "Higher values require the blocker to face the incoming projectile more directly.")
    double minFacingAlignment = 0.1;
    @ConfigDoc(value = "Controls Xp Per Damage Shielded for the Blocking Shield Wall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerDamageShielded = 3.0;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
