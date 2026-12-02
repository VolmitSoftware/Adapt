package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;

/** Chronos leading Blocking, second ability: a Second Chance rewind undoes the shield's wear and an axe's shield cooldown. */
public final class UnwornShield extends RecallKit<UnwornShield.Config> {
  private static final Id CUE = Id.adapt("chronos/unworn_shield");
  private final RecallWear wear = new RecallWear();

  public UnwornShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().restoredByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    if (e.damage() > 0 && BlockingShields.isShield(e.item()) && getActiveLevel(e.player()) > 0) {
      wear.record(e.player().uuid(), e.item(), e.damage(), System.currentTimeMillis());
    }
  }

  @Override
  protected void arrived(PlayerRef player, Recall recall) {
    fire(player, null, player.location(), false, recall);
  }

  @Override
  protected void forget(UUID player) {
    wear.forget(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    Recall recall = context(Recall.class);
    PlayerRef player = use.player();
    if (recall == null) {
      return Outcome.MISSED;
    }
    Hand hand = shieldHand(player);
    int restored = 0;
    if (hand != null) {
      ItemRef shield = player.inventory().hand(hand);
      int lost = wear.take(player.uuid(), shield, false, recall.markAt(), recall.castAt());
      restored = Math.min(shield.damage(), (int) Math.round(lost * byLevel(getConfig().restoredByLevel, use.level())));
      if (restored > 0) {
        shield.setDamage(shield.damage() - restored);
        player.inventory().setHand(hand, shield);
      }
    }
    boolean cooled = player.hasCooldown(BlockingShields.SHIELD);
    if (cooled) {
      player.setCooldown(BlockingShields.SHIELD, 0);
    }
    if (restored <= 0 && !cooled) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0D, 1.1D, 0D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.particle(Particles.WAX_ON, 6, 0, 0.2D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private static Hand shieldHand(PlayerRef player) {
    if (isShield(player.inventory().offHand())) {
      return Hand.OFF_HAND;
    }
    return isShield(player.inventory().mainHand()) ? Hand.MAIN_HAND : null;
  }

  private static boolean isShield(ItemRef item) {
    return ItemKinds.isItem(item) && BlockingShields.isShield(item);
  }

  @ConfigDescription("A Second Chance rewind undoes the wear on your shield in the rewound window and clears its axe cooldown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the shield durability lost in the rewound window that comes back, at levels 1, 2 and 3.", impact = "Higher values give back more durability; 1 undoes all of it.")
    double[] restoredByLevel = {0.5D, 0.75D, 1D};
  }
}
