package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneInkVeil;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.seaborne.SeaborneKit;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Seaborne, third ability: a Slipstream slide or an air dash while wet, as Leviathan counts it (in
 * water, under rain, or inside Rain-Fed's grace after drying off), leaves Ink Veil's cloud where the move started.
 * Creatures inside are blinded and drop you, and shots fired from inside the cloud are swallowed.
 */
public final class InkKick extends PairAbility<InkKick.Config> {
  public static final Id CUE = Id.adapt("agility/ink_kick");
  private static final Rgb INK = new Rgb(24, 22, 34);
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final double CLOUD_LIFT = 0.8D;
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(this, this::watches, this::moved);
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watches, this::moved);
  private static final int PLAYER_BLIND_TICKS = 20;
  private static final int CHECK_TICKS = 5;
  private static final Id SQUIRT = Id.minecraft("entity.squid.squirt");
  private static final Set<Id> SHOTS = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"),
      Id.minecraft("dragon_fireball"), Id.minecraft("shulker_bullet"), Id.minecraft("wither_skull"),
      Id.minecraft("wind_charge"), Id.minecraft("breeze_wind_charge"), Id.minecraft("firework_rocket"));
  private final Map<UUID, Cloud> clouds = new ConcurrentHashMap<>();

  public InkKick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().cloudTicks * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileLaunchEvent e) {
    if (clouds.isEmpty() || !(e.projectile().shooter() instanceof LivingRef shooter)
        || !RangedProjectiles.isArrowLike(e.projectile()) && !SHOTS.contains(e.projectile().type())) {
      return;
    }
    for (Cloud cloud : clouds.values()) {
      if (cloud.covers(shooter) && cloud.mayAffect(shooter)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (clouds.isEmpty() || e.target() == null || !(e.entity() instanceof MobRef mob)) {
      return;
    }
    Cloud cloud = clouds.get(e.target().uuid());
    if (cloud != null && cloud.covers(mob) && cloud.mayAffect(mob)) {
      e.setCancelled(true);
      if (mob.target() != null && mob.target().uuid().equals(cloud.owner.uuid())) {
        LoseTarget.dropOwned(mob);
      }
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      end(player);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    end(e.player());
  }

  private void end(PlayerRef player) {
    Cloud cloud = clouds.remove(player.uuid());
    if (cloud != null) {
      cloud.close();
    }
  }

  @Override
  public void unregister() {
    clouds.values().forEach(Cloud::close);
    clouds.clear();
    super.unregister();
  }

  private boolean watches(PlayerRef player) {
    return getActiveLevel(player) > 0 && wet(player);
  }

  private void moved(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  /** Wet as Leviathan counts it: in water, under rain, or still inside Rain-Fed's grace. */
  static boolean wet(PlayerRef player) {
    if (SeaborneWet.isWet(player)) {
      return true;
    }
    Leviathan leviathan = PairAbility.owned(Leviathan.ID, Leviathan.class);
    return leviathan != null && leviathan.wetUntil(player.uuid()) > System.currentTimeMillis();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc start = use.at() == null ? player.location() : use.at();
    double radius = Math.min(16D, byLevel(getConfig().radiusByLevel, use.level()));
    int ticks = (int) Math.min(1_200L, getConfig().cloudTicks);
    if (!Double.isFinite(radius) || radius <= 0D || ticks <= 0 || !wet(player)) {
      return Outcome.MISSED;
    }
    Loc center = start.add(0D, CLOUD_LIFT, 0D);
    end(player);
    Cloud cloud = new Cloud(player, center, radius, ticks);
    clouds.put(player.uuid(), cloud);
    cloud.field = SeaborneInkVeil.openInkField(player, center, radius, ticks,
        (Field field, EntityRef entered) -> {
          if (entered instanceof LivingRef living) {
            cloud.enter(living);
          }
        }).orElse(null);
    if (cloud.field == null) {
      SeaborneInkVeil.drawInk(this, player, center, radius, ticks, 1D);
    }
    cloud.update();
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Vec3 heading = AgilityMoves.thrown(player).withY(0D);
    Vec3 kick = heading.lengthSquared() > 1.0E-4D ? heading.normalize() : player.location().direction().withY(0D);
    cue(start, new FxCue(CUE, FxArgs.builder().id("ability", getId()).color("tint", INK).number("dx", kick.x())
        .number("dz", kick.z()).flag("field", cloud.field != null).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.burst(Particles.SQUID_INK, 12, radius / 3D).sound(SQUIRT, 0.7F, 0.9F));
    return Outcome.QUIET;
  }

  /** One hit per entrant. Walking in and out cannot refresh the one-second PvP cap. */
  private final class Cloud {
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final long endTick;
    private final Set<UUID> blinded = ConcurrentHashMap.newKeySet();
    private Field field;

    Cloud(PlayerRef owner, Loc center, double radius, int ticks) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.endTick = AgilityMoves.now() + ticks;
    }

    boolean covers(LivingRef target) {
      Loc at = target.location();
      return clouds.get(owner.uuid()) == this && AgilityMoves.now() < endTick
          && center.sameWorld(at) && center.distanceSquared(at) <= radius * radius;
    }

    boolean mayAffect(LivingRef living) {
      return (living instanceof PlayerRef || living instanceof MobRef && living.has(EntityTrait.MONSTER)
          && !TargetRules.claimed(living)) && !living.isDead() && living.isValid()
          && TargetRules.harmable(InkKick.this, owner, living) && getActiveDamageLevel(owner, living) > 0;
    }

    void enter(LivingRef living) {
      if (blinded.contains(living.uuid()) || !covers(living)) {
        return;
      }
      AdaptApi.scheduler().runEntity(living, () -> {
        if (!covers(living) || !mayAffect(living) || !blinded.add(living.uuid())) {
          return;
        }
        int ticks = (int) (endTick - AgilityMoves.now());
        int duration = living instanceof PlayerRef ? Math.min(PLAYER_BLIND_TICKS, ticks) : ticks;
        if (duration > 0) {
          living.addEffect(EffectInstance.of(BLINDNESS, duration, 0));
          if (living instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(owner.uuid())) {
            LoseTarget.dropOwned(mob);
          }
        }
      });
    }

    void update() {
      if (clouds.get(owner.uuid()) != this) {
        return;
      }
      long left = endTick - AgilityMoves.now();
      if (left <= 0 || !owner.isOnline() || owner.isDead() || !center.sameWorld(owner.location())
          || !isRuntimeRegistered() || getActiveLevel(owner) <= 0) {
        end(owner);
        return;
      }
      if (field == null || !field.active()) {
        for (LivingRef living : SeaborneKit.around(owner, center, radius)) {
          enter(living);
        }
      }
      if (!AdaptApi.scheduler().runEntity(owner, this::update, Math.min(CHECK_TICKS, left))) {
        end(owner);
      }
    }

    void close() {
      if (field != null && field.active()) {
        field.close();
      }
    }
  }

  @ConfigDescription("Sliding or dashing while wet leaves an ink cloud that blinds creatures and stops their shots.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the ink cloud at levels 1, 2 and 3, in blocks.", impact = "Higher values cover more chasers.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Ticks the cloud hangs and blinds creatures inside it.", impact = "Higher values buy more time.")
    long cloudTicks = 60L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
