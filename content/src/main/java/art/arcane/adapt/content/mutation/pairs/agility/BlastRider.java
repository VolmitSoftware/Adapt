package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Nether, third ability: when an explosion throws you, a jump soon after rides the blast further and
 * you land without fall damage.
 */
public final class BlastRider extends PairAbility<BlastRider.Config> {
  private static final Id CUE = Id.adapt("agility/blast_rider");
  private static final Id CUE_LAND = Id.adapt("agility/blast_rider_land");
  private final Map<UUID, Long> blastAt = playerState();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  private final Map<UUID, Boolean> riding = playerState();

  public BlastRider(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().throwByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    if (e.cause() == DamageCause.FALL) {
      if (riding.remove(player.uuid()) != null) {
        e.setCancelled(true);
        land(player);
      }
      return;
    }
    if ((e.cause() == DamageCause.BLOCK_EXPLOSION || e.cause() == DamageCause.ENTITY_EXPLOSION)
        && getActiveLevel(player) > 0) {
      blastAt.put(player.uuid(), AgilityMoves.now());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    boolean ground = player.isOnGround();
    Boolean before = wasOnGround.put(id, ground);
    if (ground && before != null && !before && !riding.isEmpty() && riding.remove(id) != null) {
      land(player);
    }
    Long at = blastAt.get(id);
    if (at == null || before == null || !before || ground || player.velocity().y() <= getConfig().jumpVelocity) {
      return;
    }
    blastAt.remove(id);
    if (AgilityMoves.now() - at <= getConfig().windowTicks) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    MotionPush.velocity(player, player.velocity().multiply(byLevel(getConfig().throwByLevel, use.level())));
    riding.put(player.uuid(), true);
    cue(player, new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.EXPLOSION, 1, 0.1D)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  private void land(PlayerRef player) {
    cue(player.location(), FxCue.of(CUE_LAND), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.crack(this, player.location(), 1.3D, 20, FxKind.AESTHETIC, player);
      fx.sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.4F, 1.4F);
    });
  }

  @ConfigDescription("A jump soon after an explosion throws you rides the blast further, and the landing does not hurt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much the jump multiplies the throw at levels 1, 2 and 3.", impact = "Higher values ride blasts further.")
    double[] throwByLevel = {1.4D, 1.7D, 2D};
    @ConfigDoc(value = "Ticks after the blast a jump still rides it.", impact = "Higher values give more time to jump.")
    long windowTicks = 15L;
    @ConfigDoc(value = "Least upward speed leaving the ground that counts as a jump, in blocks per tick.", impact = "Higher values need a cleaner jump.")
    double jumpVelocity = 0.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
