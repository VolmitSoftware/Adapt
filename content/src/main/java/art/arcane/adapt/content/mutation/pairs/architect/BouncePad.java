package art.arcane.adapt.content.mutation.pairs.architect;

import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.Map;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Architect leading Kinetics, first ability: Magic Foundation's tinted glass bounces you like slime and takes the fall,
 * and from level 2 mobs landing on glass near you bounce too.
 */
public final class BouncePad extends PairAbility<BouncePad.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final double GRAVITY = 0.08D;
  private final Map<UUID, Boolean> bouncers = new ConcurrentHashMap<>();

  public BouncePad(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_block"));
    MotionLedger.onReset(this, (BouncePad self, PlayerRef player) -> self.bouncers.remove(player.uuid()));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bounceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(e.entity() instanceof LivingRef landing)
        || !TINTED_GLASS.equals(landing.world().blockAt(landing.location()).relative(BlockFace.DOWN).type())) {
      return;
    }
    PlayerRef owner = landing instanceof PlayerRef player ? player : owner(landing);
    if (owner != null && getActiveLevel(owner) > 0 && (owner == landing || getActiveLevel(owner) >= 2)) {
      fire(owner, landing, landing.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    EntityRef landing = e == null ? null : e.entity();
    if (landing == null) {
      return Outcome.MISSED;
    }
    double height = Math.max(0D, landing.fallDistance()) * byLevel(getConfig().bounceByLevel, use.level());
    e.setCancelled(true);
    landing.setFallDistance(0F);
    if (landing instanceof PlayerRef bouncer && predicted(bouncer, use.level())) {
      cue(landing.location(), FxCue.of(ArchitectDeclarations.Cues.SLAB_RIPPLE), FxPriority.TRAIL, FxKind.AESTHETIC,
          use.player(), (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_SLIME_BLOCK_FALL, 0.8F, 1.0F));
      return Outcome.INSTANT;
    }
    if (height >= 0.5D) {
      double speed = Math.min(getConfig().maxSpeed, Math.sqrt(2D * GRAVITY * height));
      if (landing instanceof PlayerRef player) {
        player.sendVerticalMotion(speed);
      } else {
        landing.setVelocity(landing.velocity().withY(speed));
      }
    }
    fx(landing.location(), FxPriority.TRAIL, FxKind.AESTHETIC, use.player()).sound(Sounds.BLOCK_SLIME_BLOCK_FALL, 0.8F, 1.0F);
    return Outcome.INSTANT;
  }

  /**
   * Whether the bounce kernel already moved this player on the client. The first landing lends the kernel and
   * bounces as before.
   */
  private boolean predicted(PlayerRef player, int level) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return false;
    }
    if (bouncers.putIfAbsent(player.uuid(), Boolean.TRUE) == null) {
      motion.grant(player, ArchitectDeclarations.BOUNCE_PAD, new MotionTuning(level,
          Map.of("bounce", getConfig().maxSpeed * byLevel(getConfig().bounceByLevel, level) * 0.5D)));
      return false;
    }
    return true;
  }

  /** The nearest player within reach who has the ability, for a mob landing on glass. */
  private @Nullable PlayerRef owner(LivingRef mob) {
    double reach = getConfig().mobReach;
    PlayerRef best = null;
    double bestDistance = reach * reach;
    for (EntityRef entity : mob.nearbyEntities(reach, reach, reach)) {
      if (entity instanceof PlayerRef player && getActiveLevel(player) > 0) {
        double distance = player.location().distanceSquared(mob.location());
        if (distance <= bestDistance) {
          best = player;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Magic Foundation glass bounces what lands on it and takes the fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the fall height bounced back at levels 1, 2 and 3.", impact = "Higher values bounce higher.")
    double[] bounceByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "How near you a mob must land on glass to bounce, in blocks.", impact = "Higher values bounce mobs farther from you.")
    double mobReach = 16D;
    @ConfigDoc(value = "Most upward speed a bounce gives, in blocks per tick.", impact = "Lower values cap tall bounces.")
    double maxSpeed = 2.5D;
  }
}
