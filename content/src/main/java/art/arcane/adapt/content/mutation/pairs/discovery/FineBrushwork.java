package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Crafting, second ability: a brush you crafted yourself rolls Archaeologist's rewards again when
 * it finishes a suspicious block.
 */
public final class FineBrushwork extends PairAbility<FineBrushwork.Config> {
  static final DataKey<String> CRAFTER = DataKey.adapt("brush_crafter", DataCodecs.STRING);
  private static final Id BRUSH = Id.minecraft("brush");

  public FineBrushwork(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, rolls(level), 1);
    statLore(v, Format.pc(share(level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if (result != null && BRUSH.equals(result.type()) && getActiveLevel(e.player()) > 0) {
      ItemRef stamped = result.copy();
      stamped.data().set(CRAFTER, e.player().uuid().toString());
      e.setCurrentItem(stamped);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBrushEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (PairFinds.finishesBrush(e) && getActiveLevel(player) > 0 && BRUSH.equals(hand.type())
        && player.uuid().toString().equals(hand.data().get(CRAFTER))) {
      fire(player, null, e.block().center(), Mutations.farmed(e.block()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    double chance = bonusChance(player) * share(use.level());
    double rare = PairFinds.rareChance(player, getConfig().rareChanceWithoutArchaeologist);
    int found = 0;
    for (int roll = 0; roll < rolls(use.level()); roll++) {
      if (random.nextDouble() < chance) {
        PairFinds.give(player, DiscoveryArchaeologist.rollReward(random.nextDouble() < rare), use.center());
        found++;
      }
    }
    if (found <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), new FxCue(Id.adapt("discovery/brushed_find"), FxArgs.builder().flag("mark", true).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WAX_ON, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /** Archaeologist's bonus roll chance at the player's level; the config's without Archaeologist. */
  double bonusChance(PlayerRef player) {
    DiscoveryArchaeologist archaeologist = PairAbility.owned(DiscoveryArchaeologist.ID, DiscoveryArchaeologist.class);
    int level = archaeologist == null ? 0 : archaeologist.getActiveLevel(player);
    return level <= 0 ? getConfig().rollChanceWithoutArchaeologist : archaeologist.getBonusRollChance(level);
  }

  int rolls(int level) {
    return Math.max(0, byLevel(getConfig().rollsByLevel, level));
  }

  double share(int level) {
    return Math.max(0D, byLevel(getConfig().chanceShareByLevel, level));
  }

  @ConfigDescription("A brush you crafted yourself rolls Archaeologist's rewards again on each finished block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra reward rolls at levels 1, 2 and 3.", impact = "Higher values roll more rewards per block.")
    int[] rollsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Share of Archaeologist's reward chance each extra roll gets at levels 1, 2 and 3.", impact = "Higher values make the extra rolls land more often.")
    double[] chanceShareByLevel = {0.5D, 1D, 1D};
    @ConfigDoc(value = "Reward chance used when you have not learned Archaeologist.", impact = "Higher values make extra rolls likelier.")
    double rollChanceWithoutArchaeologist = 0.12D;
    @ConfigDoc(value = "Rare reward chance used when you have not learned Archaeologist.", impact = "Higher values make extra rolls rarer finds.")
    double rareChanceWithoutArchaeologist = 0.04D;
  }
}
