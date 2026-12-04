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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftPearls;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Herbalism, third ability: with no plain ender pearl to spend, a Void Skin save spends chorus fruit
 * instead. Just before the save, the fruit is turned into the one pearl it pays; when no save follows, the trade is
 * undone.
 */
public final class ChorusEscape extends PairAbility<ChorusEscape.Config> {
  private static final Id CUE = Id.adapt("rift/chorus_escape");

  private static final Id CHORUS_FRUIT = Id.minecraft("chorus_fruit");
  private final Map<UUID, Integer> lent = new ConcurrentHashMap<>();

  public ChorusEscape(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, fruit(level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void lend(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !RiftVoidSkin.isLethalDamage(player.health(), e.finalDamage())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || RiftSaveReactions.escaping(player)) {
      return;
    }
    int reserve = RiftSaveReactions.reserve(player, System.currentTimeMillis());
    int fruit = fruit(level);
    if (reserve < 0 || RiftPearls.plainPearls(player) > reserve || !player.inventory().contains(CHORUS_FRUIT, fruit)) {
      return;
    }
    player.inventory().removeItem(CHORUS_FRUIT, fruit);
    giveOrDrop(player, AdaptApi.platform().host().items().create(RiftVoidSkin.ENDER_PEARL, 1));
    Loc hand = RiftFidelity.hand(player);
    RiftFidelity.intoTear(this, AdaptApi.platform().host().items().create(CHORUS_FRUIT, 1), hand.add(0D, 0.35D, 0D),
        hand, player);
    lent.put(player.uuid(), fruit);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void settle(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Integer fruit = lent.remove(player.uuid());
    if (fruit == null) {
      return;
    }
    if (RiftSaveReactions.escaping(player)) {
      fire(player, null, player.location(), false);
      return;
    }
    if (RiftPearls.takePlainPearl(player)) {
      giveOrDrop(player, AdaptApi.platform().host().items().create(CHORUS_FRUIT, fruit));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    cue(use.center(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> cueFx
        .particle(Particles.PORTAL, 16, 0, 0.8D, 0, 0.4D, 0.2D)
        .particle(Particles.WITCH, 4, 0, 1.0D, 0, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  private static void giveOrDrop(PlayerRef player, ItemRef item) {
    for (ItemRef leftover : player.inventory().addItem(item)) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
  }

  private int fruit(int level) {
    return Math.max(1, byLevel(getConfig().fruitByLevel, level));
  }

  @ConfigDescription("With no plain ender pearl, a Void Skin save spends chorus fruit instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chorus fruit spent in place of one ender pearl, at levels 1, 2 and 3.", impact = "Higher values make each save cost more fruit.")
    int[] fruitByLevel = {3, 2, 1};
  }
}
