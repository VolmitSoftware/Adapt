package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.item.TimeBottleFill;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Golemancy leading Chronos, second ability: each Dormant Golem you carry banks the time it sleeps into the Time in a
 * Bottle you carry, up to a limit.
 */
public final class DormantHours extends PairAbility<DormantHours.Config> {
  public DormantHours(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
    setInterval(60_000);
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().bankedMillisPerHourByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().capMillisByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  /** One minute of sleep for every Dormant Golem the player carries. */
  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), Mutations.farmed(player, null));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    int sleeping = 0;
    int bottleSlot = -1;
    ItemRef bottle = null;
    List<Integer> statues = new ArrayList<>();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty()) {
        continue;
      }
      if (GolemItems.kindOf(item).filter((GolemItemKind kind) -> kind == GolemItemKind.DORMANT_GOLEM).isPresent()) {
        sleeping += item.amount();
        statues.add(slot);
      } else if (bottle == null && ChronoTimeBottle.isBindableItem(item)) {
        bottle = item;
        bottleSlot = slot;
      }
    }
    if (sleeping <= 0 || bottle == null) {
      return Outcome.MISSED;
    }
    double cap = byLevel(getConfig().capMillisByLevel, use.level()) / 1000D;
    double stored = ChronoTimeBottle.getStoredSeconds(bottle);
    double banked = sleeping * byLevel(getConfig().bankedMillisPerHourByLevel, use.level()) / 1000D / 60D;
    boolean banking = stored < cap;
    for (int slot : statues) {
      clock(player, slot, inventory.item(slot), banking);
    }
    if (!banking) {
      return Outcome.MISSED;
    }
    double filled = Math.min(cap, stored + banked);
    ChronoTimeBottle.setStoredSeconds(bottle, filled);
    inventory.setItem(bottleSlot, bottle);
    TimeBottleFill.pour(player, bottleSlot, stored / Math.max(1D, cap), filled / Math.max(1D, cap));
    return Outcome.INSTANT;
  }


  /** Shows the tiny clock on a carried statue while it banks time, and takes it off once the bottle is full. */
  private static void clock(PlayerRef player, int slot, ItemRef statue, boolean banking) {
    boolean shows = ItemVariants.shows(statue, ItemVariants.DORMANT_CLOCK);
    if (banking && !shows && statue.itemModel() == null && ItemVariants.apply(statue, ItemVariants.DORMANT_CLOCK)) {
      player.inventory().setItem(slot, statue);
    } else if (!banking && shows) {
      ItemVariants.clear(statue, ItemVariants.DORMANT_CLOCK);
      player.inventory().setItem(slot, statue);
    }
  }

  @ConfigDescription("Dormant Golems you carry bank their sleep into the Time in a Bottle you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time banked per hour a Dormant Golem sleeps at levels 1, 2 and 3, in milliseconds.", impact = "Higher values fill the bottle faster.")
    long[] bankedMillisPerHourByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Most time the bottle fills to from sleeping golems at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let the bottle hold more.")
    long[] capMillisByLevel = {300_000L, 600_000L, 900_000L};
  }
}
