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
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Nether, third ability: a soft, half-drawn arrow at a calm adult piglin hands it a gold ingot from your
 * inventory instead of hurting it, so it barters with you as Piglin Broker trades, and Fetch Shot brings the result
 * to you. Full-draw shots and piglins already after you are hurt as usual.
 */
public final class GoldenShot extends PairAbility<GoldenShot.Config> {
  private static final Id PIGLIN = Id.minecraft("piglin");
  private static final Id GOLD_INGOT = Id.minecraft("gold_ingot");
  private static final int PENDING_LIMIT = 64;
  private static final long HANDED_TICKS = 60L;
  private static final ProjectileMemo<Boolean> SOFT = ProjectileMemo.create();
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

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && !ArrowShots.fullDraw(e) && getActiveLevel(player) > 0) {
      SOFT.set(ArrowShots.arrow(e), true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.damager() instanceof ProjectileRef arrow) || !SOFT.has(arrow)
        || !PIGLIN.equals(e.entity().type()) || !(e.entity() instanceof MobRef piglin) || getActiveLevel(player) <= 0
        || (piglin.target() != null && piglin.target().uuid().equals(player.uuid()))
        || !AdaptApi.platform().host().animals().isAdult(piglin)
        || (player.gameMode() != GameMode.CREATIVE && !player.inventory().contains(GOLD_INGOT, getConfig().ingotsPerShot))) {
      return;
    }
    if (fire(player, piglin, piglin.location(), false)) {
      e.setCancelled(true);
      SOFT.remove(arrow);
      if (ArrowShots.movable(arrow)) {
        arrow.remove();
      }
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
    int ingots = getConfig().ingotsPerShot;
    if (piglin == null) {
      return Outcome.MISSED;
    }
    if (player.gameMode() != GameMode.CREATIVE && player.inventory().removeItem(GOLD_INGOT, ingots) < ingots) {
      return Outcome.MISSED;
    }
    ItemEntityRef handed = piglin.world().dropItem(piglin.location().position(),
        AdaptApi.platform().host().items().create(GOLD_INGOT, ingots));
    handed.setThrower(player.uuid());
    // Fetch Shot pulls every drop around the same hit, so for a moment the ingot belongs to the piglin alone.
    handed.setOwner(piglin.uuid());
    AdaptApi.scheduler().runEntity(handed, () -> handed.setOwner(null), HANDED_TICKS);
    if (pending.size() < PENDING_LIMIT || pending.containsKey(piglin.uuid())) {
      pending.put(piglin.uuid(), new Pending(player.uuid(), AdaptApi.clock().tick() + getConfig().barterTicks));
    }
    cue(piglin.location().add(0D, 1D, 0D), FxCue.of(RangedPairCues.GOLDEN_CATCH), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WAX_ON, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private record Pending(UUID player, long untilTick) {
  }

  @ConfigDescription("A half-drawn arrow at a calm piglin hands it gold from your inventory, and its barter comes to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Gold ingots one shot hands over.", impact = "Higher values spend more gold per shot.")
    int ingotsPerShot = 1;
    @ConfigDoc(value = "Ticks the handed ingot's barter is still sent to you.", impact = "Higher values wait longer for slow piglins.")
    int barterTicks = 300;

    public Config() {
      cooldownMillisByLevel = new long[]{7000L, 4500L, 2500L};
    }
  }
}
