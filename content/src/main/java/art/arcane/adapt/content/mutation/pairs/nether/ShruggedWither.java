package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Nether leading Ranged, third ability: when Wither hurts you or your resistance stops it, your next arrows carry Wither I. */
public final class ShruggedWither extends PairAbility<ShruggedWither.Config> {
  private static final Id WITHER = Id.minecraft("wither");
  private final Map<UUID, Charge> charges = new ConcurrentHashMap<>();
  private final Set<UUID> withering = ConcurrentHashMap.newKeySet();

  public ShruggedWither(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().arrowsByLevel, level), 1);
    statLore(v, Format.duration(getConfig().witherTicks * 50L, 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.WITHER && e.entity() instanceof PlayerRef player
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef arrow = e.projectile();
    if (e.isCancelled() || charges.isEmpty() || !arrow.has(EntityTrait.ARROW) || !(arrow.shooter() instanceof PlayerRef shooter)) {
      return;
    }
    Charge charge = charges.get(shooter.uuid());
    if (charge == null) {
      return;
    }
    int level = getActiveLevel(shooter);
    long now = System.currentTimeMillis();
    if (level <= 0 || charge.expiresAt() <= now) {
      drop(shooter);
      return;
    }
    int left = charge.left() - 1;
    if (left <= 0) {
      drop(shooter);
    } else {
      charges.put(shooter.uuid(), new Charge(left, charge.expiresAt()));
      pips(shooter, left, byLevel(getConfig().arrowsByLevel, level), charge.expiresAt() - now);
    }
    withering.add(arrow.uuid());
    cue(arrow,
        new FxCue(NetherDeclarations.Cues.SKULL,
        FxArgs.builder().id("sound", Id.minecraft("entity.wither_skeleton.step")).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, shooter, (FxEmitter fallback) -> {
        });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (withering.isEmpty() || !withering.remove(e.damager().uuid()) || !(e.entity() instanceof LivingRef target)
        || !(e.damager() instanceof ProjectileRef arrow) || !(arrow.shooter() instanceof PlayerRef shooter)
        || e.isCancelled() || e.finalDamage() <= 0D || !canDamageTarget(shooter, target)) {
      return;
    }
    target.addEffect(EffectInstance.of(WITHER, getConfig().witherTicks, 0));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (!withering.isEmpty()) {
      withering.remove(e.entity().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    charges.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    drop(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    drop(e.player());
  }

  private void drop(PlayerRef player) {
    if (charges.remove(player.uuid()) != null && ScreenPort.current().renders(player)) {
      ScreenPort.current().clearHud(player, HudWidgets.PIPS);
    }
  }

  private void pips(PlayerRef player, int count, int max, long remainingMillis) {
    ScreenPort screen = ScreenPort.current();
    if (screen.renders(player)) {
      screen.hud(player, HudWidgets.PIPS, FxArgs.builder().integer(HudWidgets.COUNT, count)
          .integer(HudWidgets.MAX, max).text(HudWidgets.KEY, getId().toString())
          .integer(HudWidgets.TICKS, (int) Math.max(1L, remainingMillis / 50L)).build());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void hunt(EntityDeathEvent e) {
    PlayerRef hunter = e.killer();
    if (hunter != null && !e.platformCancelled() && !GolemKillCredit.isGolemKill(e.entity())
        && (e.entity().has(EntityTrait.MONSTER) || e.entity().has(EntityTrait.ENEMY))
        && getActiveLevel(hunter) > 0 && !Mutations.farmed(hunter, e.entity())) {
      fire(hunter, null, hunter.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int arrows = byLevel(getConfig().arrowsByLevel, use.level());
    long now = System.currentTimeMillis();
    Charge held = charges.get(player.uuid());
    if (held != null && held.expiresAt() > now && held.left() >= arrows) {
      return Outcome.MISSED;
    }
    long lasting = Math.max(1, getConfig().chargeTicks) * 50L;
    charges.put(player.uuid(), new Charge(arrows, now + lasting));
    pips(player, arrows, arrows, lasting);
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.WITHER_TIP, FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.FUNCTIONAL, player,
        () -> fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).burst(Particles.SOUL,
        6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Kill a wild monster or withstand Wither to coat your next arrows with Wither I. A fresh kill refills spent charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrows charged each time, at levels 1, 2 and 3.", impact = "Higher values wither more targets.")
    int[] arrowsByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long a charged arrow withers its target, in ticks.", impact = "Higher values wither longer.")
    int witherTicks = 60;
    @ConfigDoc(value = "How long charged arrows stay charged, in ticks.", impact = "Higher values keep the charge longer before it fades.")
    int chargeTicks = 600;
  }

  private record Charge(int left, long expiresAt) {
  }
}
