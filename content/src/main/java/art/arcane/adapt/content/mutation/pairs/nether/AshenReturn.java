package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Nether leading Rift, first ability: lava never keeps you. Fall into it, or burn low in it, and you blink out to the last
 * solid block you stood on, spending one plain ender pearl.
 */
public final class AshenReturn extends PairAbility<AshenReturn.Config> {
  static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private final Map<UUID, Loc> safe = playerState();

  public AshenReturn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healthBelowByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedBlock() || !player.isOnGround() || player.isInLava() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef below = player.world().blockAt(player.location()).relative(0, -1, 0);
    if (solidFooting(below)) {
      safe.put(player.uuid(), below.center().add(0D, 0.5D, 0D).withRotation(player.location().yaw(), player.location().pitch()));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.LAVA || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    int level = getActiveLevel(player);
    boolean low = player.health() - e.finalDamage() < byLevel(getConfig().healthBelowByLevel, level);
    boolean fell = player.fallDistance() >= getConfig().fallBlocks;
    if (level > 0 && (low || fell) && safe.containsKey(player.uuid()) && hasPearl(player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    safe.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc to = safe.get(player.uuid());
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (to == null || e == null || !to.sameWorld(player.location())
        || !RiftBlinkPath.isSafeDestination(to, player.height())
        || !solidFooting(to.world().blockAt(to).relative(0, -1, 0))) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    Loc admitted = RiftBlink.admitPredicted(this, player, from, to);
    if (admitted == null || admitted.distanceSquared(to) > 1.0E-6D) {
      return Outcome.MISSED;
    }
    boolean paid = player.gameMode() != GameMode.CREATIVE;
    ItemRef pearl = AdaptApi.platform().host().items().create(ENDER_PEARL, 1);
    if (paid && player.inventory().removeSimilar(pearl, 1) != 1) {
      return Outcome.MISSED;
    }
    CompletableFuture<Boolean> jump = player.teleport(admitted, TeleportCause.PLUGIN);
    if (jump.isDone()) {
      if (jump.isCompletedExceptionally() || !Boolean.TRUE.equals(jump.getNow(false))) {
        if (paid) {
          NetherKit.give(player, pearl);
        }
        return Outcome.MISSED;
      }
    } else if (paid) {
      jump.whenComplete((Boolean arrived, Throwable failure) -> {
        if (failure != null || !Boolean.TRUE.equals(arrived)) {
          AdaptApi.scheduler().runEntity(player, () -> NetherKit.give(player, pearl));
        }
      });
    }
    e.setCancelled(true);
    cue(from.add(0D, 1D, 0D), FxCue.of(NetherDeclarations.Cues.RIFT_TEAR), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.ASH, 16, 0.5D));
    player.setFireTicks(0);
    player.setFallDistance(0F);
    cue(to.add(0D, 1D, 0D), FxCue.of(NetherDeclarations.Cues.RIFT_TEAR), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .burst(Particles.REVERSE_PORTAL, 16, 0.5D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 0.9F));
    if (ScreenPort.current().renders(player)) {
      ScreenPort.current().play(player, ScreenFx.pulse(AdaptIds.ScreenEffects.SCREEN_RUSH, 0.25F, 8));
    }
    return Outcome.INSTANT;
  }

  private static boolean solidFooting(BlockRef floor) {
    return floor.isSolid() && !floor.isLiquid() && !floor.type().equals(Id.minecraft("magma_block"))
        && !floor.type().equals(Id.minecraft("cactus"));
  }

  private static boolean hasPearl(PlayerRef player) {
    return player.gameMode() == GameMode.CREATIVE
        || player.inventory().containsAtLeast(AdaptApi.platform().host().items().create(ENDER_PEARL, 1), 1);
  }

  @ConfigDescription("A fall into lava or a dangerous burn sends you back to your last safe footing for one plain pearl. The landing must still be clear, solid and open to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health the lava must drop you below to blink, at levels 1, 2 and 3.", impact = "Higher values blink you out sooner.")
    double[] healthBelowByLevel = {5D, 7D, 10D};
    @ConfigDoc(value = "Fall in blocks that counts as falling into the lava, which blinks you at any health.", impact = "Lower values catch shorter falls.")
    float fallBlocks = 2.5F;

    public Config() {
      cooldownMillisByLevel = new long[]{35_000L, 24_000L, 15_000L};
    }
  }
}
