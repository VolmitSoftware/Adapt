package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityKip;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Rift leading Agility, third ability: after a Void Skin save, your next jump is a stronger Kip-Up launch. */
public final class VoidKip extends PairAbility<VoidKip.Config> {
  private final Map<UUID, Long> armedUntil = new ConcurrentHashMap<>();
  private final Set<UUID> predicted = ConcurrentHashMap.newKeySet();
  private final Set<UUID> launchedOnClient = ConcurrentHashMap.newKeySet();
  private volatile @Nullable Subscription launches;

  public VoidKip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_block"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().launchMultiplierByLevel, level), 1) + "x", 1);
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level > 0 && RiftMoves.isVoidSave(e)) {
      long window = byLevel(getConfig().windowMillisByLevel, level);
      armedUntil.put(player.uuid(), System.currentTimeMillis() + window);
      RiftFidelity.layer(player, RiftFidelity.SHELL_LAYER, 0, RiftFidelity.RIFT, (int) Math.max(1L, window / 50L));
      predict(player, level, window);
    }
  }

  /**
   * Hands the armed launch to the predicted Jump kernel, so the client pushes the player the tick Jump is pressed; the
   * server hears the push and settles it. Does nothing where kernels do not run.
   */
  private void predict(PlayerRef player, int level, long windowMillis) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return;
    }
    if (launches == null) {
      launches = motion.onAct(RiftDeclarations.KERNEL_VOID_KIP, this::launched);
    }
    motion.grant(player, RiftDeclarations.KERNEL_VOID_KIP, new MotionTuning(level, Map.of("speed", launchSpeed(level))));
    predicted.add(player.uuid());
    AdaptApi.scheduler().runEntity(player, () -> disarm(player), Math.max(1L, windowMillis / 50L) + 1L);
  }

  private void launched(PlayerRef player, MotionResult result) {
    Long until = armedUntil.remove(player.uuid());
    disarm(player);
    if (until == null || System.currentTimeMillis() > until) {
      return;
    }
    launchedOnClient.add(player.uuid());
    try {
      fire(player, null, player.location(), false);
    } finally {
      launchedOnClient.remove(player.uuid());
    }
  }

  private void disarm(PlayerRef player) {
    if (predicted.remove(player.uuid())) {
      MotionLedger.port().revoke(player, RiftDeclarations.KERNEL_VOID_KIP);
    }
  }

  private double launchSpeed(int level) {
    return getConfig().launchSpeed * byLevel(getConfig().launchMultiplierByLevel, level);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    Long until = armedUntil.get(player.uuid());
    if (until == null || predicted.contains(player.uuid())) {
      return;
    }
    if (System.currentTimeMillis() > until) {
      armedUntil.remove(player.uuid(), until);
      return;
    }
    if (AgilityKip.eligible(player) && fire(player, null, player.location(), false)) {
      armedUntil.remove(player.uuid(), until);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    armedUntil.remove(e.player().uuid());
    predicted.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    AgilityKip.speedBurst(this, player, 0, Math.max(10, getConfig().speedBurstTicks));
    double speed = launchSpeed(use.level());
    Vec3 heading = look.normalize();
    RiftFidelity.hideLayer(player, RiftFidelity.SHELL_LAYER);
    if (!launchedOnClient.contains(player.uuid())
        && !MotionLedger.port().impulse(player, new Vec3(heading.x() * speed, 0D, heading.z() * speed))) {
      AgilityKip.push(this, player, heading, speed);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("After a Void Skin save, your next jump launches you like a stronger Kip-Up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Kip-Up launch strength multiplier at levels 1, 2 and 3.", impact = "Higher values throw you farther from where you landed.")
    double[] launchMultiplierByLevel = {1.2D, 1.5D, 2D};
    @ConfigDoc(value = "Time after a save in which a jump launches you, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values give longer to jump.")
    long[] windowMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Horizontal speed of a plain Kip-Up launch before the multiplier.", impact = "Higher values launch harder at every level.")
    double launchSpeed = 0.5D;
    @ConfigDoc(value = "How long the Kip-Up speed burst lasts after the launch, in ticks.", impact = "Higher values keep the extra speed longer.")
    int speedBurstTicks = 40;
  }
}
