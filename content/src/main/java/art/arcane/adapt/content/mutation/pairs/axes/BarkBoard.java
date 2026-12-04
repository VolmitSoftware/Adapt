package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Blocking, second ability: while you carry Bark Hide stacks, blocked hits eat bark instead of your
 * shield's durability, and the spent bark mends the shield a little. The shield's wear is set back a tick after the
 * hit, once the server has taken its share.
 */
public final class BarkBoard extends PairAbility<BarkBoard.Config> {
  private final Map<UUID, Integer> blocked = new ConcurrentHashMap<>();

  public BarkBoard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spruce_planks"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerStackByLevel, level), 1);
    statLore(v, byLevel(getConfig().mendByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isBlocking() || getActiveLevel(player) <= 0
        || shieldHand(player) == null || AxesKit.barkStacks(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    blocked.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    Hand hand = shieldHand(player);
    if (e == null || hand == null) {
      return Outcome.MISSED;
    }
    int count = blocked.merge(player.uuid(), 1, Integer::sum);
    boolean spends = count >= byLevel(getConfig().blocksPerStackByLevel, use.level());
    if (spends) {
      blocked.remove(player.uuid());
      if (AxesKit.spendBark(player, 1) <= 0) {
        return Outcome.MISSED;
      }
      AxesKit.cue(this, player, AxesDeclarations.CUE_PLATE_TO_SHIELD, FxArgs.builder()
          .number("offhand", hand == Hand.OFF_HAND ? 1 : 0).build(), FxPriority.COMBAT, player, () -> {
      });
    }
    int mend = spends ? byLevel(getConfig().mendByLevel, use.level()) : 0;
    int was = player.inventory().hand(hand).damage();
    AdaptApi.scheduler().runEntity(player, () -> restore(player, hand, Math.max(0, was - mend)), 1);
    return spends ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static void restore(PlayerRef player, Hand hand, int damage) {
    ItemRef shield = player.inventory().hand(hand);
    if (!BlockingShields.isShield(shield) || shield.isUnbreakable()) {
      return;
    }
    shield.setDamage(Math.min(shield.damage(), damage));
    player.inventory().setHand(hand, shield);
  }

  private static Hand shieldHand(PlayerRef player) {
    if (BlockingShields.isShield(player.inventory().offHand())) {
      return Hand.OFF_HAND;
    }
    return BlockingShields.isShield(player.inventory().mainHand()) ? Hand.MAIN_HAND : null;
  }

  @ConfigDescription("Blocked hits eat Bark Hide stacks instead of shield durability, and spent bark mends the shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocked hits per Bark Hide stack spent at levels 1, 2 and 3.", impact = "Higher values make bark last longer.")
    int[] blocksPerStackByLevel = {3, 2, 1};
    @ConfigDoc(value = "Durability each spent stack mends at levels 1, 2 and 3.", impact = "Higher values keep shields fresher.")
    int[] mendByLevel = {2, 3, 4};
  }
}
