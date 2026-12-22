package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Rift leading Chronos, first ability: each blink or pearl landing leaves a Stasis bubble where you left. */
public final class BlinkWake extends PairAbility<BlinkWake.Config> {
  private final ChronosStasis stasis = new ChronosStasis(this, () -> new ChronosStasis.Tuning(false,
      getConfig().slownessAmplifier, getConfig().jumpLockAmplifier, 20, 250L, 10, 400L, 0D, 0D, 0, -1));

  public BlinkWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
    setInterval(50);
  }

  @Override
  public void unregister() {
    stasis.shutdown();
    super.unregister();
  }

  @Override
  public void onTick() {
    stasis.tick();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().bubbleMillisByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().radius, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftArrivals.blinkedOrPearled(e)) {
      return;
    }
    fire(player, null, RiftMoves.from(e), false, e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    stasis.quit(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (e.entity() instanceof ProjectileRef projectile) {
      stasis.forgetProjectile(projectile.uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    if (e == null || !stasis.isAccepting()) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Loc center = RiftMoves.from(e).add(0D, 1D, 0D);
    ChronosStasis.StasisBubble bubble = stasis.open(use.player(), center, getConfig().radius, now,
        now + byLevel(getConfig().bubbleMillisByLevel, use.level()));
    if (bubble == null) {
      return Outcome.MISSED;
    }
    stasis.castFx(bubble);
    HudStatus.cooldown(use.player(), this, cooldownMillis(use.level()));
    RiftFidelity.tear(this, center, use.player());
    return Outcome.INSTANT;
  }

  @ConfigDescription("Each blink or pearl landing leaves a Stasis bubble where you left.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the bubble lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold chasers and projectiles longer.")
    long[] bubbleMillisByLevel = {3_000L, 4_000L, 6_000L};
    @ConfigDoc(value = "Radius of the bubble in blocks.", impact = "Higher values catch more of what chased you.")
    double radius = 6D;
    @ConfigDoc(value = "Slowness amplifier on mobs inside the bubble.", impact = "Higher values pin mobs harder.")
    int slownessAmplifier = 5;
    @ConfigDoc(value = "Jump lock on mobs inside the bubble, from 0 (none) to -6 (no jumping).", impact = "More negative values stop jumping more.")
    int jumpLockAmplifier = -6;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
