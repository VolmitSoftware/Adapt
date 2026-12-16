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
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.chronos.RewindAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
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
 * Ranged leading Chronos, second ability: a Second Chance rewind, the one rewind a mutated Chronos keeps, puts back
 * into your quiver part of the arrows consumed in the rewound window. Pickup, unloading and an earlier
 * recovery are not losses.
 */
public final class UnspentQuiver extends RewindAbility<UnspentQuiver.Config> {
  private static final int SHOT_LIMIT = 64;
  private static final Id INFINITY = Id.minecraft("infinity");
  private static final ProjectileMemo<Shot> IN_FLIGHT = ProjectileMemo.create();
  private final Map<UUID, Deque<Shot>> shots = playerState();

  public UnspentQuiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(SecondChance.ID);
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
    if (player == null || !e.consumeItem() || !ArrowShots.holds(ammo, ArrowShots.ARROW)
        || player.gameMode() == GameMode.CREATIVE || e.bow().enchantmentLevel(INFINITY) > 0
        || getActiveLevel(player) <= 0) {
      return;
    }
    ProjectileRef arrow = ArrowShots.arrow(e);
    if (!ArrowShots.ARROW.equals(arrow.type()) || arrow.pickupRule() != ArrowPickup.ALLOWED
        || RangedProjectiles.isCopy(arrow) || IN_FLIGHT.has(arrow)) {
      return;
    }
    Deque<Shot> fired = shots.computeIfAbsent(player.uuid(), (UUID unused) -> new ArrayDeque<>());
    Shot shot = new Shot(AdaptApi.clock().tick());
    IN_FLIGHT.set(arrow, shot);
    fired.addLast(shot);
    while (fired.size() > SHOT_LIMIT) {
      fired.pollFirst();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof ProjectileRef arrow && e.finalDamage() > 0D && arrow.pierceLevel() == 0) {
      Shot shot = IN_FLIGHT.get(arrow);
      if (shot != null) {
        shot.hitTick = AdaptApi.clock().tick();
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (!(e.entity() instanceof ProjectileRef arrow)) {
      return;
    }
    Shot shot = IN_FLIGHT.get(arrow);
    if (shot == null) {
      return;
    }
    IN_FLIGHT.remove(arrow);
    // Mod loaders report both pickup and impact as DISCARD. Only a consuming hit proves a loss.
    shot.spent = arrow.pickupRule() == ArrowPickup.ALLOWED && switch (e.cause()) {
      case DEATH, DESPAWN -> true;
      case DISCARD -> shot.hitTick == AdaptApi.clock().tick();
      default -> false;
    };
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shots.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!ArrowShots.active(SecondChance.ID, SecondChance.class, player)) {
      return Outcome.MISSED;
    }
    long since = AdaptApi.clock().tick() - getConfig().rewindWindowTicks;
    Deque<Shot> fired = shots.remove(player.uuid());
    if (fired == null) {
      return Outcome.MISSED;
    }
    int count = 0;
    for (Shot shot : fired) {
      count += shot.tick >= since && shot.spent ? 1 : 0;
    }
    int back = Math.min(count, (int) Math.floor(count * byLevel(getConfig().refundByLevel, use.level())));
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

  private static final class Shot {
    private final long tick;
    private long hitTick = Long.MIN_VALUE;
    // The arrow can be removed on a different region from its owner.
    private volatile boolean spent;

    private Shot(long tick) {
      this.tick = tick;
    }
  }

  @ConfigDescription("A Second Chance rewind puts back part of the arrows you shot and lost in the window it rewound.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of the rewound window's arrows put back at levels 1, 2 and 3.", impact = "Higher values refund more arrows.")
    double[] refundByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks of shots a rewind takes back, matching the few seconds Second Chance rewinds.", impact = "Higher values refund shots from further back.")
    int rewindWindowTicks = 200;
  }
}
