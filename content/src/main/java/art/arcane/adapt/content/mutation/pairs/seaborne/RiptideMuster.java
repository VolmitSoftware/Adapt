package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemLeap;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * Seaborne leading Golemancy, second ability: a thrown trident that hits a creature sends every combat golem you own in
 * range surging to it on a leap that takes about a second. Each golem lands beside the target with a shove ring and
 * is ordered to attack it.
 */
public final class RiptideMuster extends PairAbility<RiptideMuster.Config> {
  private static final int RING_TICKS = 10;
  /** Peak height of a drag-free arc that lands on its launch height after T ticks, under gravity 0.08, is T squared over 100. */
  private static final double APEX_PER_TICK_SQUARED = 0.01D;

  public RiptideMuster(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().surgeTicks * 50L, 0), 2);
    statLore(v, Format.f(getConfig().shoveRadius, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    if (player == null || !(e.hitEntity() instanceof LivingRef target) || target.isDead() || getActiveLevel(player) <= 0
        || !TargetRules.harmable(this, player, target)) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<GolemHandle> golems = OwnedGolems.within(player, player.location(), byLevel(getConfig().rangeByLevel, level),
        RiptideMuster::fights);
    int sent = 0;
    for (int slot = 0; slot < golems.size(); slot++) {
      GolemHandle golem = golems.get(slot);
      Loc spot = landing(player, golem.entity(), target, slot, golems.size());
      if (spot != null && launch(player, golem, target, spot, sent)) {
        sent++;
      }
    }
    if (sent == 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "seaborne.riptide_muster.golems", sent);
    return Outcome.QUIET;
  }

  private static boolean fights(GolemHandle handle) {
    MobRef body = handle.entity();
    return body != null && body.isValid() && !body.isDead() && handle.body().fights() && GolemCombat.enabled(handle);
  }

  /** The spot beside the target, spread by golem, that the golem may stand on and see the target from. */
  private @Nullable Loc landing(PlayerRef player, MobRef body, LivingRef target, int slot, int count) {
    Vec3 from = target.location().position().subtract(body.location().position()).withY(0D);
    double base = Math.atan2(-from.z(), -from.x()) + slot * (2D * Math.PI / count);
    double land = getConfig().landBlocks;
    Loc eye = body.location().add(0D, body.height(), 0D);
    Loc aim = target.location().add(0D, target.height() * 0.5D, 0D);
    if (!RiftBlinkPath.hasClearSight(eye, aim)) {
      return null;
    }
    for (double radius : new double[]{land, land + 1D, Math.max(1D, land - 1D)}) {
      Loc spot = target.location().add(Math.cos(base) * radius, 0D, Math.sin(base) * radius);
      if (SafeTeleport.admits(this, player, body, spot)) {
        return spot;
      }
    }
    return null;
  }

  private boolean launch(PlayerRef player, GolemHandle golem, LivingRef target, Loc spot, int order) {
    MobRef body = golem.entity();
    double apex = getConfig().surgeTicks * getConfig().surgeTicks * APEX_PER_TICK_SQUARED;
    Supplier<Boolean> leap = () -> GolemLeap.leap(golem, spot, apex, (GolemHandle landed) -> land(player, landed, target));
    if (AdaptApi.scheduler().owns(body)) {
      if (!leap.get()) {
        return false;
      }
    } else {
      AdaptApi.scheduler().runEntity(body, () -> leap.get());
    }
    order(golem, target);
    boolean voiced = order < Signature.ACCENT_CAP;
    cue(body, new FxCue(SeaborneDeclarations.Cues.RIPTIDE_MUSTER, FxArgs.builder().vector("to", spot.position())
            .number("height", body.height()).flag("land", false).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.SPLASH, 8, 0D, 0.2D, 0D, 0.5D, 0.1D)
              .particle(Particles.BUBBLE_POP, 4, 0D, 0.6D, 0D, 0.4D, 0.02D);
          if (voiced) {
            fallback.sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.5F, 1.2F);
          }
        });
    return true;
  }

  private void order(GolemHandle golem, LivingRef target) {
    long until = System.currentTimeMillis() + getConfig().holdMillis;
    GolemancyRuntime.brain(golem.entity()).ifPresent((GolemBrain brain) -> brain.command(target, until));
  }

  /** The golem landed: the creatures around it are shoved away, players too, and it goes back to the target. */
  private void land(PlayerRef player, GolemHandle golem, LivingRef target) {
    MobRef body = golem.entity();
    if (body == null || !body.isValid() || getActiveLevel(player) <= 0) {
      return;
    }
    Config config = getConfig();
    Loc at = body.location();
    int shoved = 0;
    for (EntityRef near : body.nearbyEntities(config.shoveRadius, config.shoveRadius, config.shoveRadius)) {
      if (near instanceof LivingRef creature && !(creature instanceof PlayerRef) && !creature.uuid().equals(body.uuid())
          && !creature.isDead() && TargetRules.harmable(this, player, creature) && !TargetRules.claimed(creature)) {
        Vec3 away = creature.location().position().subtract(at.position()).withY(0D);
        Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(config.shoveSpeed);
        creature.setVelocity(creature.velocity().add(push).withY(config.shoveLift));
        shoved++;
      }
    }
    order(golem, target);
    addStat(player, "seaborne.riptide_muster.shoves", shoved);
    cue(at, new FxCue(SeaborneDeclarations.Cues.RIPTIDE_MUSTER, FxArgs.builder().number("radius", config.shoveRadius)
            .flag("land", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.ring(Particles.SPLASH, config.shoveRadius * 0.6D, 16, 0.1D)
              .particle(Particles.dust(SkillMaterial.GOLEMANCY_COPPER, 0.8F), 3, 0D, 0.2D, 0D, 0.3D, 0D)
              .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.6F, 0.9F);
          PackScene ring = PackScene.open(this, at.add(0D, 0.05D, 0D), 48D, RING_TICKS + 4, FxKind.AESTHETIC, player, 0.3D);
          if (ring != null) {
            double span = config.shoveRadius * 2D;
            ring.part(PackLook.SHOCK_RING, SkillMaterial.SEABORNE_WATER, Vec3.ZERO, new Vec3(span, 0.05D, span), Quat.IDENTITY, 0D);
            ring.start(3, RING_TICKS);
            ring.later(RING_TICKS - 3, () -> ring.end(5, 1.4D));
          }
        });
  }

  @ConfigDescription("A thrown trident that hits a creature sends your golems in range surging to it on a rush of water to land beside it and attack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you golems answer the throw at levels 1, 2 and 3, in blocks.", impact = "Higher values call golems from farther away.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Ticks a golem's surge takes from launch to landing.", impact = "Higher values give a slower, higher arc.")
    int surgeTicks = 20;
    @ConfigDoc(value = "Radius of the shove ring where a golem lands, in blocks.", impact = "Higher values shove more mobs aside.")
    double shoveRadius = 3D;
    @ConfigDoc(value = "Horizontal speed the shove gives mobs, in blocks per tick; 0.5 is about 3 blocks.", impact = "Higher values shove mobs farther.")
    double shoveSpeed = 0.5D;
    @ConfigDoc(value = "Upward speed the shove gives mobs, in blocks per tick.", impact = "Higher values lift mobs higher.")
    double shoveLift = 0.25D;
    @ConfigDoc(value = "How far from the target a golem lands, in blocks.", impact = "Higher values spread the golems wider.")
    double landBlocks = 2D;
    @ConfigDoc(value = "How long golems keep to the target after the call, in milliseconds.", impact = "Higher values keep golems on the target longer.")
    long holdMillis = 6_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
