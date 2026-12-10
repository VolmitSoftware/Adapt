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
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.nether.SkullSteer;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


public class NetherSkullYeet extends SimpleAdaptation<NetherSkullYeet.Config> {
  public static final Id ID = Id.adapt("nether/skull_toss");
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.netherskullyeet.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);

  private final NetherSkullToss toss = new NetherSkullToss(this)
      .sparing(() -> getConfig().isIgnorePassiveMobs())
      .onKill((PlayerRef thrower, LivingRef dead) -> withAdaptedPlayer(thrower, () -> skullKill(thrower, dead)));
  /** Witherbound: the player whose skull struck each mob, by mob. */
  private final Map<UUID, UUID> witheredBy = new ConcurrentHashMap<>();

  public NetherSkullYeet() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(NetherSkullToss.WITHER_SKELETON_SKULL);
    setInterval(2314);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_skeleton_skull"))
        .key("challenge_nether_skull_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_skeleton_skull"))
        .key("challenge_nether_skull_kills_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_skeleton_skull"))
        .key("challenge_nether_skull_long_bomb")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.HIDDEN)
        .build());
    registerMilestone("challenge_nether_skull_100", "nether.skull-yeet.skulls-thrown", 100, 300);
    registerMilestone("challenge_nether_skull_kills_50", "nether.skull-yeet.skull-kills", 50, 500);
    NetherSkullToss.onThrow(getClass().getName(), (PlayerRef player, Thrown skull) -> seek(player, skull.entity()));
    NetherSkullToss.onImpact(getClass().getName(), (NetherSkullToss.Impact impact) -> {
      if (impact.owner() == this && impact.entity() instanceof LivingRef struck) {
        Witherbound.mark(this, impact.thrower(), struck, witheredBy);
      }
    });
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    int cooldown = cooldownSeconds(getConfig().getBaseCooldown(), getConfig().getLevelCooldown(), level);
    v.addLore(TextFormat.GREEN + String.valueOf(cooldown) + TextFormat.GRAY + " " + Text.key("adapt.nether.skull_toss.lore1").resolve());
  }

  public static int cooldownSeconds(int baseCooldown, int levelCooldown, int level) {
    return Math.max(1, baseCooldown - (levelCooldown * level));
  }

  private int getCooldownSeconds(PlayerRef p) {
    return cooldownSeconds(getConfig().getBaseCooldown(), getConfig().getLevelCooldown(), getActiveLevel(p));
  }

  @ReceiveCancelledEvents
  @Handle(ignoreCancelled = false)
  public void onRightClick(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (preferenceEnabled(p, SNEAK) && !p.isSneaking()) {
      return;
    }
    withAdaptedPlayer(p, () -> {
      if (toss.toss(e, p, getCooldownSeconds(p) * 1000L, 100)) {
        addStat(p, "nether.skull-yeet.skulls-thrown", 1);
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    if (NetherSkullToss.thrownBy(e.projectile(), this) && e.projectile().shooter() instanceof PlayerRef p) {
      seek(p, e.projectile());
    }
  }

  /** Bends a skull a masterworked player threw toward the nearest hostile ahead of them. */
  private void seek(PlayerRef p, EntityRef skull) {
    if (!masterworked(p) || getActiveLevel(p) <= 0) {
      return;
    }
    LivingRef target = hostileAhead(p, getConfig().getMasterworkSeekRange(), getConfig().getMasterworkSeekConeDegrees());
    if (target != null) {
      SkullSteer.steer(skull, target, getConfig().getMasterworkSeekTurn(), getConfig().getMasterworkSeekTicks());
    }
  }

  /** The nearest untamed hostile mob within {@code range} blocks and {@code coneDegrees} of where the player looks. */
  private @Nullable LivingRef hostileAhead(PlayerRef p, double range, double coneDegrees) {
    Loc eye = p.eyeLocation();
    Vec3 look = eye.direction().normalize();
    double minimumDot = Math.cos(Math.toRadians(coneDegrees));
    LivingRef best = null;
    double bestDistance = range * range;
    for (EntityRef entity : p.world().entitiesIn(Box.around(eye.position(), range, range, range),
        (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef))) {
      LivingRef living = (LivingRef) entity;
      if (living.isDead() || !living.has(EntityTrait.ENEMY) || living.tameOwner() != null || !canDamageTarget(p, living)) {
        continue;
      }
      Vec3 to = living.location().position().add(0D, living.height() * 0.5D, 0D).subtract(eye.position());
      double distance = to.lengthSquared();
      if (distance < bestDistance && distance > 1.0E-6D && to.normalize().dot(look) >= minimumDot) {
        best = living;
        bestDistance = distance;
      }
    }
    return best;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void protectPassiveMobs(EntityDamageByEntityEvent e) {
    if (NetherSkullToss.spares(this, e, getConfig().isIgnorePassiveMobs())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void markWithered(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef skull && skull.type().equals(NetherSkullToss.WITHER_SKULL)
        && skull.shooter() instanceof PlayerRef p && e.entity() instanceof LivingRef struck) {
      Witherbound.mark(this, p, struck, witheredBy);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void protectBlocks(EntityExplodeEvent e) {
    NetherSkullToss.protectBlocks(this, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void forgetSkull(EntityRemoveEvent e) {
    NetherSkullToss.forget(e);
    witheredBy.remove(e.entity().uuid());
  }

  @Handle(ignoreCancelled = false)
  public void onEntityDeath(EntityDeathEvent e) {
    if (e.platformCancelled()) {
      return;
    }
    LivingRef dead = e.entity();
    Witherbound.spread(this, dead, witheredBy);
    LastDamage last = dead.lastDamage();
    if (last != null
        && last.damager() != null
        && last.damager().type().equals(NetherSkullToss.WITHER_SKULL)
        && last.damager() instanceof ProjectileRef skull
        && skull.shooter() instanceof PlayerRef p) {
      withAdaptedPlayer(p, () -> skullKill(p, dead));
    }
  }

  private void skullKill(PlayerRef p, LivingRef dead) {
    addStat(p, "nether.skull-yeet.skull-kills", 1);

    boolean longBomb = isLongBomb(p.location(), dead.location(), 40D);
    Loc at = dead.location().add(0D, 0.5D, 0D);
    cue(at, new FxCue(NetherDeclarations.Cues.SKULL_KILL, FxArgs.builder().number("radius", longBomb ? 2.5D : 1.5D)
            .flag("long", longBomb).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
          ElementLooks.flamesRig(this, dead.location(), longBomb ? 2.5D : 1.5D, 0.45D, true, 12, FxKind.AESTHETIC, p);
          FxEmitter emit = fallback
              .particle(Particles.SMOKE, 8, 0D, 0D, 0D, 0.4D, 0.02D)
              .sound(Sounds.ENTITY_WITHER_HURT, 0.6F, 1.1F);
          if (longBomb) {
            ElementLooks.flamesRig(this, dead.location(), 1.5D, 0.6D, false, 12, FxKind.AESTHETIC, p);
            emit.particle(Particles.FLASH, 1, 0D, 0.5D, 0D, 0D, 0.0D)
                .chord(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.7F, 1.0F, Sounds.ENTITY_WITHER_HURT, 0.3F, 1.8F);
          }
        });
    if (longBomb) {
      if (AdaptApi.settings().advancements() && !getPlayer(p).isGranted(getId(), "challenge_nether_skull_long_bomb")) {
        getPlayer(p).grant(getId(), "challenge_nether_skull_long_bomb");
      }
    }
  }

  static boolean isLongBomb(Loc source, Loc target, double minimumDistance) {
    return source.world() != null
        && source.world().equals(target.world())
        && source.distanceSquared(target) >= minimumDistance * minimumDistance;
  }



  static void tossDeniedFx(Adaptation<?> owner, PlayerRef p) {
    Loc eye = p.eyeLocation();
    Fx.cue(owner, eye, new FxCue(NetherDeclarations.Cues.SKULL_DENIED, FxArgs.builder()
            .vector("direction", eye.direction()).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.SMOKE, 3, 0D, 0D, 0D, 0.1D, 0.0D)
            .sound(Sounds.BLOCK_CONDUIT_DEACTIVATE, 0.6F, 0.8F));
  }

  static void tossFx(Adaptation<?> owner, PlayerRef p, Loc spawn, Vec3 dir, EntityRef skull) {
    Fx.now(owner, spawn, FxPriority.GAMEPLAY, FxKind.AESTHETIC, p)
        .particle(Particles.FLAME, 3, 0D, 0D, 0D, 0.15D, 0.02D)
        .particle(Particles.SMOKE, 3, 0D, 0D, 0D, 0.15D, 0.01D)

        .particle(Particles.SOUL, 4, 0D, 0D, 0D, 0.1D, 0.02D)
        .chord(Sounds.ENTITY_WITHER_SHOOT, 1.0F, 1.0F, Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.4F, 1.3F);
    if (skull != null) {
      FxTimeline.follow(owner, skull, FxKind.AESTHETIC, p)
          .duration(60)
          .priority(FxPriority.TRAIL)
          .cullRadius(48)
          .frame((f, tick, progress) -> f.particle(Particles.SOUL, 2, 0D, 0D, 0D, 0.02D, 0.0D)
              .particle(Particles.FLAME, 1, 0D, 0D, 0D, 0.02D, 0.0D))
          .start();
    }
  }

  @ConfigDescription("Throw Wither Skulls that explode on impact.")
  public static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Prevent Skull Toss explosions from damaging passive and neutral mobs.", impact = "When enabled, direct skull impact damage is unchanged.")
    private boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Controls Base Cooldown for the Nether Skull Yeet adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private int baseCooldown = 15;
    @ConfigDoc(value = "Controls Level Cooldown for the Nether Skull Yeet adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private int levelCooldown = 5;
    @ConfigDoc(value = "How far ahead a thrown skull looks for a hostile to curve toward while Nether is masterworked, in blocks.", impact = "Higher values pick targets further away.")
    private double masterworkSeekRange = 24;
    @ConfigDoc(value = "How wide the cone in front of you is that a seeking skull picks its target from, in degrees from your aim.", impact = "Higher values pick targets further off your aim.")
    private double masterworkSeekConeDegrees = 30;
    @ConfigDoc(value = "How sharply a seeking skull turns each step, from 0 to 1.", impact = "Higher values home harder; the turn is meant to stay gentle.")
    private double masterworkSeekTurn = 0.1;
    @ConfigDoc(value = "How long a seeking skull keeps turning, in ticks.", impact = "Higher values follow targets further.")
    private int masterworkSeekTicks = 60;
    @ConfigDoc(value = "Witherbound Mastery: blocks around a mob that dies withered by you that its Wither spreads to.", impact = "Higher values spread the Wither to mobs further away.")
    private double witherboundRadius = 8;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 3;
      initialCost = 3;
    }

    public boolean isIgnorePassiveMobs() {
      return ignorePassiveMobs;
    }

    public void setIgnorePassiveMobs(boolean ignorePassiveMobs) {
      this.ignorePassiveMobs = ignorePassiveMobs;
    }

    public int getBaseCooldown() {
      return baseCooldown;
    }

    public int getLevelCooldown() {
      return levelCooldown;
    }

    public double getMasterworkSeekRange() {
      return masterworkSeekRange;
    }

    public double getMasterworkSeekConeDegrees() {
      return masterworkSeekConeDegrees;
    }

    public double getMasterworkSeekTurn() {
      return masterworkSeekTurn;
    }

    public int getMasterworkSeekTicks() {
      return masterworkSeekTicks;
    }

    public double getWitherboundRadius() {
      return Math.max(0D, witherboundRadius);
    }
  }
}
