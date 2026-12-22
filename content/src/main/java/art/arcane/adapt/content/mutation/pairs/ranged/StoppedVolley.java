package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedKeys;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Chronos, second ability: the Bow Key while drawing stops time for the archer's arrows. Every arrow
 * loosed while it holds hangs in the air a block in front of the bow, aimed where it was aimed, until the key is
 * pressed again or the hold runs out, when all of them fly at once, harder. The arrows are the real ones, so a hold
 * that ends any other way lets them go on their stored lines with their pickup rule untouched.
 */
public final class StoppedVolley extends PairAbility<StoppedVolley.Config> {
  private static final int SHIMMER_EVERY_TICKS = 10;
  private static final int PHASE_OPEN = 0;
  private static final int PHASE_HOLD = 1;
  private static final int PHASE_RELEASE = 2;
  private final Map<UUID, Session> sessions = playerState();

  public StoppedVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"));
  }

  @Override
  public void unregister() {
    for (Session session : List.copyOf(sessions.values())) {
      session.end(false);
    }
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxArrowsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().sessionMillis, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** Whether {@code player} has time stopped for their arrows now. */
  boolean holding(PlayerRef player) {
    return sessions.containsKey(player.uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    Session open = sessions.get(e.player().uuid());
    PlayerRef player = RangedKeys.bowKey(e, this);
    if (player == null) {
      return;
    }
    if (open != null) {
      open.end(true);
    } else if (player.isHandRaised()) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.projectile(getConfig().projectiles, arrow)) {
      return;
    }
    Session session = sessions.get(player.uuid());
    if (session != null) {
      session.hold(arrow);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    release(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    release(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    release(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() != ChunkEvent.Phase.UNLOAD) {
      return;
    }
    for (Session session : List.copyOf(sessions.values())) {
      if (session.holdsIn(e)) {
        session.end(false);
      }
    }
  }

  private void release(PlayerRef player) {
    Session session = sessions.get(player.uuid());
    if (session != null) {
      session.end(false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (sessions.containsKey(player.uuid())) {
      return Outcome.MISSED;
    }
    Session session = new Session(player, use.level());
    sessions.put(player.uuid(), session);
    session.task = AdaptApi.scheduler().repeatEntity(player, session::tick, 1L, 1L, () -> session.end(false));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "ranged.stopped-volley.stops", 1);
    cueAt(player, player.location().add(0D, 1D, 0D), PHASE_OPEN, player.location().direction());
    return Outcome.QUIET;
  }

  private void cueAt(PlayerRef player, Loc at, int phase, Vec3 direction) {
    cue(at, new FxCue(RangedPairCues.STOPPED_VOLLEY, FxArgs.builder().integer("phase", phase).vector("direction", direction)
            .build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.END_ROD, phase == PHASE_RELEASE ? 6 : 3, 0.1D, 0.1D, 0.1D, 0.01D, 0D));
  }

  /** An arrow held in the air and the line it was loosed on. */
  private record Held(ProjectileRef arrow, Vec3 velocity, double damage) {
  }

  /** One archer's stopped moment: the arrows it holds, its clock and its end. */
  private final class Session {
    private final PlayerRef player;
    private final int level;
    private final List<Held> held = new ArrayList<>();
    private int age;
    private boolean ended;
    private @Nullable TaskHandle task;

    Session(PlayerRef player, int level) {
      this.player = player;
      this.level = level;
    }

    /** Holds {@code arrow} on its loosed line a block ahead of the bow, when the hold has room for it. */
    void hold(ProjectileRef arrow) {
      if (ended || held.size() >= byLevel(getConfig().maxArrowsByLevel, level) || arrow.velocity().lengthSquared() <= 0D) {
        return;
      }
      Vec3 velocity = arrow.velocity();
      Loc start = arrow.location();
      held.add(new Held(arrow, velocity, arrow.damage()));
      AdaptApi.scheduler().runEntity(arrow, () -> {
        if (ended || !arrow.isValid()) {
          return;
        }
        Loc ahead = start.add(velocity.normalize().multiply(getConfig().holdDistance));
        arrow.teleportKeepingRotation(ahead, TeleportCause.PLUGIN);
        arrow.setVelocity(Vec3.ZERO);
        arrow.setGravity(false);
        cueAt(player, ahead, PHASE_HOLD, velocity.normalize());
      }, 1L);
    }

    boolean holdsIn(ChunkEvent unloading) {
      for (Held h : held) {
        Loc at = h.arrow().location();
        if (at.world().uid().equals(unloading.world().uid()) && at.chunkX() == unloading.chunk().x()
            && at.chunkZ() == unloading.chunk().z()) {
          return true;
        }
      }
      return false;
    }

    void tick() {
      age++;
      if (age >= Math.max(1, Math.round(getConfig().sessionMillis / 50D))) {
        end(true);
        return;
      }
      if (age % SHIMMER_EVERY_TICKS == 0) {
        for (Held h : held) {
          if (h.arrow().isValid()) {
            cueAt(player, h.arrow().location(), PHASE_HOLD, h.velocity().normalize());
          }
        }
      }
    }

    /** Lets every held arrow go on its stored line, with the stamped damage when {@code bonus}. */
    void end(boolean bonus) {
      if (ended) {
        return;
      }
      ended = true;
      sessions.remove(player.uuid(), this);
      if (task != null) {
        task.cancel();
      }
      double stamp = bonus ? 1D + byLevel(getConfig().damageBonusByLevel, level) : 1D;
      List<ProjectileRef> flying = new ArrayList<>();
      for (Held h : held) {
        flying.add(h.arrow());
        ProjectileRef arrow = h.arrow();
        AdaptApi.scheduler().runEntity(arrow, () -> {
          if (!arrow.isValid()) {
            return;
          }
          arrow.setGravity(true);
          arrow.setDamage(h.damage() * stamp);
          arrow.setVelocity(h.velocity());
        });
      }
      flying.removeIf((ProjectileRef arrow) -> !arrow.isValid());
      if (!flying.isEmpty() && bonus && player.isOnline()) {
        cueAt(player, player.location().add(0D, 1D, 0D), PHASE_RELEASE, player.location().direction());
        ReplayedShot echo = PairAbility.owned(replayedId(), ReplayedShot.class);
        if (echo != null) {
          echo.reportVolley(player, flying);
        }
      }
    }
  }

  private Id replayedId() {
    return Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.FIRST));
  }

  @ConfigDescription("The Bow Key while drawing stops time for your arrows; they hang where loosed and all fly at once when you press it again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Most arrows the stopped moment holds at levels 1, 2 and 3.", impact = "Higher values hold a bigger volley.")
    int[] maxArrowsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Damage added to every held arrow on release at levels 1, 2 and 3, as a share.", impact = "Higher values make the released volley hit harder.")
    double[] damageBonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Milliseconds the stopped moment lasts before it lets go by itself.", impact = "Higher values give more time to set up the volley.")
    long sessionMillis = 6_000L;
    @ConfigDoc(value = "Blocks in front of the bow where a held arrow hangs.", impact = "Higher values hang the arrows further out.")
    double holdDistance = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{25_000L, 20_000L, 15_000L};
    }
  }
}
