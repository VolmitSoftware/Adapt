package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Blocking, third ability: a field thrown with a shield in the off hand also raises a small bubble on
 * the shield that walks with you, carrying the shots it stopped. The thrown bubble itself cannot move.
 */
public final class ShieldBubble extends PairAbility<ShieldBubble.Config> {
  private static final Id CUE = Id.adapt("chronos/shield_bubble");

  private static final int PULSE_TICKS = 2;
  private static final int RIG_EVERY = 8;
  private static final int SLOWNESS = 4;
  private static final int JUMP_LOCK = -6;
  private static final double SHIELD_REACH = 0.8D;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);
  private final Map<UUID, Carry> carries = new ConcurrentHashMap<>();

  public ShieldBubble(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().followTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 2);
  }

  private void opened(StasisKit.Field field) {
    PlayerRef owner = field == null ? null : AdaptApi.platform().host().player(field.owner());
    if (owner != null && BlockingShields.isShield(owner.inventory().offHand())) {
      fire(owner, null, owner.location(), false, field);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
    Carry carry = carries.remove(e.player().uuid());
    if (carry != null) {
      carry.stop();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int followTicks = byLevel(getConfig().followTicksByLevel, use.level());
    Carry carry = new Carry(player, byLevel(getConfig().radiusByLevel, use.level()), followTicks);
    Carry previous = carries.put(player.uuid(), carry);
    if (previous != null) {
      previous.stop();
    }
    carry.task = AdaptApi.scheduler().repeatEntity(player, carry::pulse, 1L, PULSE_TICKS, carry::stop);
    if (FieldPort.current().available()) {
      carry.field = FieldPort.current().attach(player, FieldSpec.builder(AdaptIds.EntityStyles.STASIS,
              byLevel(getConfig().radiusByLevel, use.level()))
          .shape(FieldSpec.Shape.SPHERE, byLevel(getConfig().radiusByLevel, use.level()))
          .lifetimeTicks(followTicks)
          .owner(player)
          .args(FxArgs.builder().id("look", AdaptIds.Cues.CHRONOS_STOPPED_AIR).flag("shield", true).build())
          .build()).orElse(null);
    }
    return Outcome.lasting(player, followTicks);
  }

  /** The shield bubble's middle: just in front of the player's chest. */
  static Loc shieldCenter(PlayerRef player) {
    Loc at = player.location();
    Vec3 facing = Vec3.fromRotation(at.yaw(), 0F).multiply(SHIELD_REACH);
    return at.add(facing.x(), 1D, facing.z());
  }

  private final class Carry {
    private final PlayerRef player;
    private final double radius;
    private final Map<UUID, Held> held = new ConcurrentHashMap<>();
    private int ticksLeft;
    private Loc last;
    private volatile TaskHandle task;
    private volatile Field field;

    private Carry(PlayerRef player, double radius, int ticks) {
      this.player = player;
      this.radius = radius;
      this.ticksLeft = ticks;
      this.last = shieldCenter(player);
    }

    private void pulse() {
      ticksLeft -= PULSE_TICKS;
      if (ticksLeft < 0 || !player.isOnline() || player.isDead()) {
        stop();
        return;
      }
      Loc center = shieldCenter(player);
      Vec3 moved = center.sameWorld(last) ? center.position().subtract(last.position()) : Vec3.ZERO;
      last = center;
      for (Held shot : held.values()) {
        ProjectileRef projectile = shot.projectile();
        if (!projectile.isValid() || projectile.isDead()) {
          held.remove(projectile.uuid());
          continue;
        }
        if (moved.lengthSquared() > 0D) {
          projectile.teleport(projectile.location().add(moved), TeleportCause.PLUGIN);
        }
        if (!shot.frozen()) {
          projectile.setVelocity(Vec3.ZERO);
        }
      }
      catchAround(center);
      cue(center, new FxCue(CUE, FxArgs.builder().number("radius", radius).build()), FxPriority.TRAIL, FxKind.AESTHETIC,
          player,
          (FxEmitter cueFx) -> {
            if (ticksLeft % RIG_EVERY < PULSE_TICKS) {
              ChronosCues.marksRig(ShieldBubble.this, center.add(0D, -0.9D, 0D), FxKind.AESTHETIC, player, radius, radius);
            }
          });
    }

    private void catchAround(Loc center) {
      double reach = radius * radius;
      for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
          (EntityRef candidate) -> candidate instanceof ProjectileRef || candidate instanceof LivingRef)) {
        if (entity.location().distanceSquared(center) > reach || entity.uuid().equals(player.uuid())) {
          continue;
        }
        if (entity instanceof ProjectileRef projectile) {
          if (held.size() < StasisKit.MAX_PINNED && !held.containsKey(projectile.uuid())
              && !player.uuid().equals(projectile.shooterId())) {
            if (ChronosFidelity.hang(projectile, ticksLeft + PULSE_TICKS * 2)) {
              held.put(projectile.uuid(), new Held(projectile, projectile.velocity(), projectile.hasGravity(), true));
              ChronosFidelity.accent(ShieldBubble.this, projectile, CUE, FxArgs.builder().number("radius", 0.3D).build(),
                  player);
            } else {
              held.put(projectile.uuid(), new Held(projectile, projectile.velocity(), projectile.hasGravity(), false));
              projectile.setGravity(false);
              projectile.setVelocity(Vec3.ZERO);
            }
          }
        } else if (entity instanceof LivingRef living && !(living instanceof PlayerRef)
            && !isProtectedFriendlyOwned(player.uuid(), living) && !Minions.isMinion(living)
            && canPVE(player, living.location())) {
          ChronosStasisField.applyStasis(ShieldBubble.this, living, SLOWNESS, JUMP_LOCK, PULSE_TICKS * 3);
        }
      }
    }

    private void stop() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      carries.remove(player.uuid(), this);
      Field shown = field;
      field = null;
      if (shown != null) {
        shown.close();
      }
      for (Held shot : held.values()) {
        ProjectileRef projectile = shot.projectile();
        if (!projectile.isValid() || projectile.isDead()) {
          continue;
        }
        if (shot.frozen()) {
          AdaptApi.scheduler().runEntity(projectile, () -> ChronosTime.release(projectile));
        } else {
          projectile.setGravity(shot.gravity());
          projectile.setVelocity(shot.velocity());
        }
      }
      held.clear();
    }
  }

  /** A caught shot; {@code frozen} when its ticks stopped for real and it resumes on its own momentum. */
  private record Held(ProjectileRef projectile, Vec3 velocity, boolean gravity, boolean frozen) {
  }

  @ConfigDescription("A field thrown with a shield in your off hand also raises a bubble on the shield that follows you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the shield bubble follows you at levels 1, 2 and 3.", impact = "Higher values carry a frozen volley farther.")
    int[] followTicksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Shield bubble radius in blocks at levels 1, 2 and 3.", impact = "Higher values stop more shots.")
    double[] radiusByLevel = {4D, 5D, 6D};
  }
}
