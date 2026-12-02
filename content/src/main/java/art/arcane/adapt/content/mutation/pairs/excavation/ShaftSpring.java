package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationMotion;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Agility, first ability: jump at the bottom of a fresh Burrow shaft to shoot back up to the top,
 * one block of lift for each block dug. The landing after the spring is cushioned, as Roll Landing does.
 */
public final class ShaftSpring extends PairAbility<ShaftSpring.Config> {
  private Subscription springKey = Subscription.NONE;

  private static final double GRAVITY = 0.08D;
  private final ShaftLog shafts = new ShaftLog();
  private final Map<UUID, Long> cushioned = new ConcurrentHashMap<>();

  public ShaftSpring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxLiftByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> {
        shafts.put(player, shaft, getConfig().windowMillis);
        int level = getActiveLevel(player);
        ExcavationFidelity.charge(player, ExcavationMotion.SHAFT_SPRING, level,
            Map.of("height", (double) Math.min(byLevel(getConfig().maxLiftByLevel, level), shaft.depth()) + 1D), 1);
      });
    }
  }

  @Override
  protected void onRuntimeActivated() {
    springKey = BindingRoute.on(this, ExcavationDeclarations.SHAFT_SPRING, this::spring);
  }

  @Override
  public void unregister() {
    springKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    if (BindingRoute.vanilla(e.player(), ExcavationDeclarations.SHAFT_SPRING)) {
      spring(e.player());
    }
  }

  private void spring(PlayerRef player) {
    Burrows.Shaft shaft = shafts.inside(player);
    if (shaft != null && shaft.atBottom(player.location()) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, shaft);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player) {
      Long until = cushioned.remove(player.uuid());
      if (until != null && until >= System.currentTimeMillis()) {
        e.setCancelled(true);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shafts.forget(e.player().uuid());
    cushioned.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Burrows.Shaft shaft = context(Burrows.Shaft.class);
    if (shaft == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    shafts.forget(player.uuid());
    int lift = Math.min(byLevel(getConfig().maxLiftByLevel, use.level()), shaft.depth()) + 1;
    if (!MotionLedger.port().available()) {
      player.setVelocity(new Vec3(0D, Math.sqrt(2D * GRAVITY * lift), 0D));
    }
    player.setFallDistance(0F);
    cushioned.put(player.uuid(), System.currentTimeMillis() + getConfig().cushionMillis);
    ExcavationFidelity.cue(this, player.location(), "shaft_spring", FxArgs.builder().integer("depth", shaft.depth())
            .build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .column(Particles.CLOUD, 8, Math.max(1D, shaft.depth()))
            .sound(Sounds.BLOCK_SLIME_BLOCK_FALL, 0.7F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Jumping at the bottom of a fresh Burrow shaft springs you back to the top.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks of lift at levels 1, 2 and 3.", impact = "Higher values clear deeper shafts.")
    int[] maxLiftByLevel = {6, 9, 12};
    @ConfigDoc(value = "Milliseconds after the dig that a jump still springs.", impact = "Higher values give you longer to jump.")
    long windowMillis = 5000L;
    @ConfigDoc(value = "Milliseconds after the spring that a fall is cushioned.", impact = "Higher values cover longer flights.")
    long cushionMillis = 5000L;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
