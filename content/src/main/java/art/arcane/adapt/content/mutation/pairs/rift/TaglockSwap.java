package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosServerSnap;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Golemancy, second ability: Ender Taglock works on your own golems. Sneak-hit one with a plain ender
 * pearl to tag it, and throwing that pearl swaps your place with the golem's.
 */
public final class TaglockSwap extends PairAbility<TaglockSwap.Config> {
  private static final Id CUE = Id.adapt("rift/taglock_swap");

  private static final String KIND = "golem";

  private static final int TETHER_TICKS = 10;
  private final Map<UUID, Long> tethered = new ConcurrentHashMap<>();
  private final ChronosServerSnap snap = new ChronosServerSnap(RiftDeclarations.KERNEL_SNAP, this::swapped);

  public TaglockSwap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("jack_o_lantern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef golem) || !player.isSneaking()
        || !RiftTaglockMarks.isTaggable(player.inventory().mainHand(), KIND) || getActiveLevel(player) <= 0
        || owned(player, golem) == null) {
      return;
    }
    e.setCancelled(true);
    String name = golem.customName() != null && !golem.customName().isBlank() ? golem.customName()
        : RiftTaglockMarks.displayName(golem.type());
    RiftTaglockMarks.tag(player, KIND, golem.uuid().toString(), Text.key(getLocalizationKey() + ".name").resolve(), name);
    cue(golem, FxCue.of(RiftCues.TAGLOCK_BIND), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.5F, 1.4F);
          RiftCues.ringRig(this, golem.location().add(0D, 1D, 0D), player, 1.4D, 0.6D);
        });
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerInteractEvent e) {
    ItemRef pearl = RiftTaglockMarks.thrown(e);
    String target = RiftTaglockMarks.target(pearl, KIND);
    if (target == null || e.useItem() == UseResult.DENY) {
      return;
    }
    e.setCancelled(true);
    PlayerRef player = e.player();
    EntityRef entity;
    try {
      entity = AdaptApi.platform().host().entity(UUID.fromString(target));
    } catch (IllegalArgumentException invalid) {
      entity = null;
    }
    if (getActiveLevel(player) > 0 && entity instanceof LivingRef golem && owned(player, golem) != null) {
      if (!fire(player, golem, golem.location(), false, new Toss(e.hand(), pearl))) {
        fizzle(player);
      }
    } else if (getActiveLevel(player) <= 0 || entity == null || gone(player, entity)) {
      RiftTaglockMarks.clear(player, e.hand(), pearl);
      RiftFidelity.clearMark(player, "swap-tether");
      fizzle(player);
    }
  }

  private void fizzle(PlayerRef player) {
    cue(player.eyeLocation(), RiftCues.fizzleAtEye(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.SMOKE, 3, 0.2D)
        .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 1F, 0.8F));
  }

  @Override
  public Outcome run(BlockUse use) {
    Toss toss = context(Toss.class);
    PlayerRef player = use.player();
    LivingRef golem = use.target();
    if (toss == null || golem == null) {
      return Outcome.MISSED;
    }
    GolemHandle handle = owned(player, golem);
    double range = byLevel(getConfig().rangeByLevel, use.level());
    Loc mine = player.location();
    Loc theirs = golem.location();
    if (handle == null || !theirs.sameWorld(mine) || theirs.distanceSquared(mine) > range * range) {
      return Outcome.MISSED;
    }
    RiftTaglockMarks.spend(player, toss.hand(), toss.pearl());
    RiftFidelity.clearMark(player, "swap-tether");
    if (!snap.snap(player, theirs.withRotation(mine.yaw(), mine.pitch()))) {
      player.teleport(theirs.withRotation(mine.yaw(), mine.pitch()), TeleportCause.PLUGIN);
    }
    RiftFidelity.tear(this, mine, player);
    golem.teleport(mine.withRotation(theirs.yaw(), theirs.pitch()), TeleportCause.PLUGIN, true);
    cue(mine, FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 14, 0, 1D, 0, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.2F));
    cue(theirs, FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 14, 0, 1D, 0, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 0.9F));
    return Outcome.INSTANT;
  }

  /** While a tagged pearl is held, a tether runs from it to its golem. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!MarkPort.current().renders(player)) {
      return;
    }
    String target = RiftTaglockMarks.target(player.inventory().mainHand(), KIND);
    long tick = AdaptApi.platform().host().currentTick();
    Long last = tethered.get(player.uuid());
    if (target == null || (last != null && tick - last < TETHER_TICKS)) {
      return;
    }
    tethered.put(player.uuid(), tick);
    EntityRef golem;
    try {
      golem = AdaptApi.platform().host().entity(UUID.fromString(target));
    } catch (IllegalArgumentException invalid) {
      return;
    }
    if (golem != null && golem.location().sameWorld(player.location())) {
      RiftFidelity.tether(player, "swap-tether", RiftFidelity.hand(player), golem.location().add(0D, 0.5D, 0D),
          TETHER_TICKS + 2);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tethered.remove(e.player().uuid());
    snap.forget(e.player().uuid());
  }

  /** The predicted half of the swap reached the golem's spot: confirm it in place. */
  private void swapped(PlayerRef player, MotionResult result) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead()) {
        player.teleport(player.location(), TeleportCause.PLUGIN);
      }
    });
  }

  /** True when {@code entity} can no longer be the player's golem: dead, retired or someone else's. */
  private static boolean gone(PlayerRef player, EntityRef entity) {
    if (!(entity instanceof LivingRef golem) || !golem.isValid() || golem.isDead()) {
      return true;
    }
    GolemHandle handle = GolemancyRuntime.handle(golem).orElse(null);
    return handle == null || handle.isRetired() || !player.uuid().equals(handle.owner());
  }

  /** The golem's handle when it is the player's own awake golem. */
  private static @Nullable GolemHandle owned(PlayerRef player, LivingRef golem) {
    GolemHandle handle = GolemancyRuntime.handle(golem).orElse(null);
    return handle != null && !handle.isRetired() && !handle.isDormant() && player.uuid().equals(handle.owner())
        && golem.isValid() && !golem.isDead() ? handle : null;
  }

  private record Toss(Hand hand, ItemRef pearl) {
  }

  @ConfigDescription("Tag your own golem with an ender pearl, then throw the pearl to swap places with it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the golem can be when you throw the pearl, at levels 1, 2 and 3, in blocks.", impact = "Higher values swap with golems farther away.")
    double[] rangeByLevel = {16D, 24D, 32D};

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 8000L, 5000L};
    }
  }
}
