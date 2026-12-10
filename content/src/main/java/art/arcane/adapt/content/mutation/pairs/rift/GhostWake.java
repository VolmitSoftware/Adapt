package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Rift leading Stealth, first ability: a Phase Step blink leaves a Phantom Decoy where you stood, with no pellet. */
public final class GhostWake extends PairAbility<GhostWake.Config> {
  public GhostWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ghast_tear"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().decoyTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftMoves.isPhase(e) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, RiftMoves.from(e), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    if (e != null && DecoyPort.current().available()) {
      return realDecoy(use, RiftMoves.from(e));
    }
    StealthShadowDecoy decoys = PairAbility.owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    if (context(PlayerTeleportEvent.class) == null || decoys == null || !decoys.isEnabled()) {
      return Outcome.MISSED;
    }
    EntityRef decoy = decoys.spawnDecoy(this, use.player(), Math.max(1, byLevel(getConfig().decoyTicksByLevel, use.level())),
        Math.max(1D, getConfig().aggroRadius), (PlayerRef owner) -> { });
    return decoy == null ? Outcome.MISSED : Outcome.INSTANT;
  }

  /**
   * The decoy is a real entity wearing the player's skin, frozen in the pose they blinked from where they left; mobs
   * path to it and swing at it, and it breaks into rift shards when struck or spent.
   */
  private Outcome realDecoy(BlockUse use, Loc from) {
    PlayerRef player = use.player();
    int ticks = Math.max(1, byLevel(getConfig().decoyTicksByLevel, use.level()));
    DecoySpec spec = DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DECOY)
        .lifetimeTicks(ticks)
        .mimicEquipment()
        .lureRadius(Math.max(1D, getConfig().aggroRadius), StealthShadowDecoy.lures(this, player))
        .onEnd((Decoy decoy) -> RiftCues.play(this, decoy.entity().location(), RiftCues.VOID_ESCAPE, player,
            (FxEmitter cueFx) -> cueFx.burst(Particles.REVERSE_PORTAL, 12, 0.4D)))
        .build();
    if (DecoyPort.current().spawn(player, from.withRotation(from.yaw(), from.pitch()), spec).isEmpty()) {
      return Outcome.MISSED;
    }
    RiftFidelity.tether(player, "ghost_wake", from.add(0D, 1D, 0D), player.location().add(0D, 1D, 0D), 20);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Phase Step blink leaves a decoy where you stood that the mobs hunting you turn on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the decoy stands at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the mobs' attention longer.")
    int[] decoyTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Reach of the decoy's pull on mobs, in blocks.", impact = "Higher values turn mobs from further away.")
    double aggroRadius = 12D;

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 12_000L, 8_000L};
    }
  }
}
