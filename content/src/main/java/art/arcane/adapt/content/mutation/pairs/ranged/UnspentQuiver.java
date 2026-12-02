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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosInstantRecall;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Chronos, second ability: a Rewind, an Instant Recall or a Second Chance rewind puts back into your
 * quiver part of the arrows you shot in the seconds it took you back through.
 */
public final class UnspentQuiver extends PairAbility<UnspentQuiver.Config> {
  private static final int SHOT_LIMIT = 64;
  private final Map<UUID, Deque<Long>> shots = playerState();

  public UnspentQuiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().refundByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    ItemRef ammo = e.consumable();
    if (player == null || !e.consumeItem() || !ArrowShots.holds(ammo, ArrowShots.ARROW) || getActiveLevel(player) <= 0) {
      return;
    }
    Deque<Long> fired = shots.computeIfAbsent(player.uuid(), (UUID unused) -> new ArrayDeque<>());
    fired.addLast(AdaptApi.clock().tick());
    while (fired.size() > SHOT_LIMIT) {
      fired.pollFirst();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.cause() != TeleportCause.PLUGIN || !shots.containsKey(player.uuid()) || getActiveLevel(player) <= 0
        || e.from().world() == null || e.to().world() == null || !e.from().world().uid().equals(e.to().world().uid())
        || e.from().distanceSquared(e.to()) < 1D) {
      return;
    }
    fire(player, null, e.to(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shots.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!ArrowShots.active(ChronosRewind.ID, ChronosRewind.class, player)
        && !ArrowShots.active(ChronosInstantRecall.ID, ChronosInstantRecall.class, player)
        && !ArrowShots.active(SecondChance.ID, SecondChance.class, player)) {
      return Outcome.MISSED;
    }
    long since = AdaptApi.clock().tick() - getConfig().rewindWindowTicks;
    Deque<Long> fired = shots.remove(player.uuid());
    int count = 0;
    for (long tick : fired == null ? new ArrayDeque<Long>() : fired) {
      count += tick >= since ? 1 : 0;
    }
    int back = (int) Math.floor(count * byLevel(getConfig().refundByLevel, use.level()));
    if (back <= 0) {
      return Outcome.MISSED;
    }
    Loc eye = player.eyeLocation();
    ArrowShots.flyHome(AdaptApi.platform().host().items().create(ArrowShots.ARROW, back),
        eye.add(eye.direction().multiply(4D)), player);
    for (ItemRef leftover : player.inventory().addItem(AdaptApi.platform().host().items().create(ArrowShots.ARROW, back))) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(RangedPairCues.UNSPENT_QUIVER, FxArgs.builder().vector("direction", eye.direction()).integer("arrows", back).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.REVERSE_PORTAL, 8, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Rewind or Instant Recall puts back part of the arrows you shot in the window it rewound.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of the rewound window's arrows put back at levels 1, 2 and 3.", impact = "Higher values refund more arrows.")
    double[] refundByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks of shots a rewind takes back, matching the few seconds Rewind and Second Chance rewind.", impact = "Higher values refund shots from further back.")
    int rewindWindowTicks = 200;
  }
}
