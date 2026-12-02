package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Nether, third ability: shooting a piglin while holding a gold ingot in the off hand hands it the
 * ingot instead of hurting it, so it barters with you as Piglin Broker trades, and Fetch Shot brings the result to you.
 */
public final class GoldenShot extends PairAbility<GoldenShot.Config> {
  private static final Id PIGLIN = Id.minecraft("piglin");
  private static final Id GOLD_INGOT = Id.minecraft("gold_ingot");
  private static final int PENDING_LIMIT = 64;
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  public GoldenShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gold_ingot"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().ingotsPerShot, 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !PIGLIN.equals(e.entity().type()) || !ArrowShots.holds(player.inventory().offHand(), GOLD_INGOT)
        || getActiveLevel(player) <= 0) {
      return;
    }
    if (fire(player, e.entity(), e.entity().location(), false)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PiglinBarterEvent e) {
    Pending trade = pending.remove(e.piglin().uuid());
    PlayerRef player = trade == null ? null : AdaptApi.platform().host().player(trade.player());
    if (player == null || !player.isOnline() || e.isCancelled() || AdaptApi.clock().tick() > trade.untilTick()) {
      return;
    }
    List<ItemRef> outcome = new ArrayList<>(e.outcome());
    e.outcome().clear();
    for (ItemRef item : outcome) {
      ArrowShots.flyHome(item, e.piglin().location().add(0D, 1D, 0D), player);
      for (ItemRef leftover : player.inventory().addItem(item)) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
    }
    cue(e.piglin().location(), FxCue.of(RangedPairCues.GOLDEN_SHOT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 6, 0.4D));
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef piglin = use.target();
    PlayerRef player = use.player();
    ItemRef gold = player.inventory().offHand();
    if (piglin == null || !ArrowShots.holds(gold, GOLD_INGOT)) {
      return Outcome.MISSED;
    }
    int ingots = Math.min(getConfig().ingotsPerShot, gold.amount());
    if (player.gameMode() != GameMode.CREATIVE) {
      gold.setAmount(gold.amount() - ingots);
      player.inventory().setOffHand(gold.amount() <= 0 ? AdaptApi.platform().host().items().empty() : gold);
    }
    ItemEntityRef handed = piglin.world().dropItem(piglin.location().position(),
        AdaptApi.platform().host().items().create(GOLD_INGOT, ingots));
    handed.setThrower(player.uuid());
    if (pending.size() < PENDING_LIMIT || pending.containsKey(piglin.uuid())) {
      pending.put(piglin.uuid(), new Pending(player.uuid(), AdaptApi.clock().tick() + getConfig().barterTicks));
    }
    cue(piglin.location().add(0D, 1D, 0D), FxCue.of(RangedPairCues.GOLDEN_CATCH), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WAX_ON, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private record Pending(UUID player, long untilTick) {
  }

  @ConfigDescription("Shooting a piglin with a gold ingot in your off hand hands it the ingot, and its barter comes to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Gold ingots one shot hands over.", impact = "Higher values spend more gold per shot.")
    int ingotsPerShot = 1;
    @ConfigDoc(value = "Ticks the handed ingot's barter is still sent to you.", impact = "Higher values wait longer for slow piglins.")
    int barterTicks = 300;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 7_000L, 4_000L};
    }
  }
}
