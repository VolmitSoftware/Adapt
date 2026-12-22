package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerAdvancementDoneEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Discovery leading Enchanting, second ability: first finds build renown, and renown ascends an enchantment already at
 * its vanilla maximum on the gear you wear or hold, by Soulforged's own list, per-item cap and hold rule.
 */
public final class FarTravelled extends PairAbility<FarTravelled.Config> {
  static final Id CUE = Id.adapt("discovery/far_travelled");
  private static final String ADVANCEMENT_RECIPES = "recipes/";
  private static final long UNIT = 100L;
  private static final EquipmentSlot[] ORDER = {EquipmentSlot.MAIN_HAND, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.HEAD, EquipmentSlot.FEET, EquipmentSlot.OFF_HAND};

  private final MutationStore.PlayerSlot<long[]> ledger;
  private final List<Subscription> subscriptions = new ArrayList<>();

  public FarTravelled(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("recovery_compass"));
    ledger = MutationStore.player(this, "renown", DataCodecs.LONG_ARRAY, 64);
    setInterval(5000);
    subscriptions.add(FirstVisits.onVisit(getId(), (PlayerRef player, GeneratedStructure structure) ->
        gain(player, getConfig().discoveryRenown)));
    subscriptions.add(SpeciesNotes.onFirstKill((PlayerRef player, Id species) -> gain(player, getConfig().discoveryRenown)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(perAscension(level), 0), 1);
    unlockLore(v, text("lore2"));
  }

  @Override
  public boolean quietVoice() {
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
        AdaptApi.scheduler().runEntity(player, () -> spendReserve(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(DiscoveryFindEvent e) {
    DiscoveryKind kind = e.kind();
    if (kind == DiscoveryKind.BIOME || kind == DiscoveryKind.ENVIRONMENT) {
      gain(e.player(), getConfig().discoveryRenown);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAdvancementDoneEvent e) {
    Id advancement = e.advancement();
    if (e.frame() != null && !Id.ADAPT.equals(advancement.namespace()) && !advancement.path().startsWith(ADVANCEMENT_RECIPES)) {
      gain(e.player(), getConfig().discoveryRenown);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerLootGenerateEvent e) {
    Loc at = e.location();
    if (at.world() == null || getActiveLevel(e.player()) <= 0) {
      return;
    }
    BlockRef chest = at.world().blockAt(at);
    if (chest.container() != null && !Mutations.farmed(chest)) {
      gain(e.player(), getConfig().containerRenown);
    }
  }

  /** Adds renown for the player and turns whole thresholds into ascensions, on the player's own thread. */
  private void gain(PlayerRef player, double renown) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      int level = getActiveLevel(player);
      if (level <= 0) {
        return;
      }
      long[] stored = read(player);
      stored[0] += Math.round(renown * UNIT);
      settle(player, level, stored);
    });
  }

  private void spendReserve(PlayerRef player) {
    int level = getActiveLevel(player);
    long[] stored = level <= 0 ? null : read(player);
    if (stored != null && stored[1] > 0) {
      settle(player, level, stored);
    }
  }

  /** Spends the reserve, then renown past the threshold: on an ascension, else into the reserve while it has room; renown past a full reserve waits just under the next threshold. */
  private void settle(PlayerRef player, int level, long[] stored) {
    long threshold = Math.max(UNIT, Math.round(perAscension(level) * UNIT));
    while (stored[1] > 0 && ascend(player)) {
      stored[1]--;
    }
    while (stored[0] >= threshold) {
      if (ascend(player)) {
        stored[0] -= threshold;
      } else if (stored[1] < getConfig().reserveCap) {
        stored[0] -= threshold;
        stored[1]++;
      } else {
        stored[0] = threshold - 1;
        break;
      }
    }
    ledger.set(player, stored);
  }

  /** Ascends one enchantment on the first eligible piece; false when nothing is eligible. */
  private boolean ascend(PlayerRef player) {
    Soulforged soulforged = owned(Soulforged.ID, Soulforged.class);
    if (soulforged == null) {
      return false;
    }
    List<Integer> order = new ArrayList<>();
    for (int slot = 0; slot < ORDER.length; slot++) {
      order.add(slot);
    }
    if (getConfig().reverseOrder) {
      Collections.reverse(order);
    }
    for (int index : order) {
      EquipmentSlot slot = ORDER[index];
      ItemRef item = player.equipment(slot);
      if (item == null || item.isEmpty() || item.enchantments().isEmpty()) {
        continue;
      }
      ItemRef copy = item.copy();
      for (Map.Entry<Id, Integer> enchantment : new ArrayList<>(copy.enchantments().entrySet())) {
        if (soulforged.ascendCapped(player, copy, enchantment.getKey())) {
          player.setEquipment(slot, copy);
          announce(player, index, enchantment.getKey(), copy.enchantmentLevel(enchantment.getKey()));
          return true;
        }
      }
    }
    return false;
  }

  private void announce(PlayerRef player, int slot, Id enchantment, int level) {
    String name = Format.capitalizeWords(enchantment.path().replace('_', ' ')) + " " + Format.toRoman(level);
    HudStatus.show(player, TextFormat.LIGHT_PURPLE + text("ascended").withMarkup("enchantment", name).resolve(player));
    FxArgs args = FxArgs.builder().entity("viewer", player.uuid()).integer("slot", slot).build();
    cue(player.location(), new FxCue(CUE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player)
        .burst(Particles.ENCHANT, 18, 0.5D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 0.6F)
        .sound(Sounds.BLOCK_BEACON_POWER_SELECT, 0.5F, 1.4F));
  }

  /** Renown of the player's ledger as whole discoveries, for the book page and tests. */
  double renown(PlayerRef player) {
    return read(player)[0] / (double) UNIT;
  }

  /** Ascensions waiting for an eligible piece. */
  int reserve(PlayerRef player) {
    return (int) read(player)[1];
  }

  private long[] read(PlayerRef player) {
    long[] stored = ledger.get(player);
    return stored == null || stored.length < 2 ? new long[2] : stored.clone();
  }

  double perAscension(int level) {
    return Math.max(1D, byLevel(getConfig().renownPerAscensionByLevel, level));
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @Override
  public void unregister() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    subscriptions.clear();
    super.unregister();
  }

  @ConfigDescription("New places and creatures build renown, and renown ascends gear past its vanilla maximum through Soulforged's rules.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Renown that buys one ascension at levels 1, 2 and 3.", impact = "Lower values ascend gear more often.")
    double[] renownPerAscensionByLevel = {12D, 10D, 8D};
    @ConfigDoc(value = "Renown for a new biome, structure type, dimension, species killed or advancement.", impact = "Higher values ascend gear sooner.")
    double discoveryRenown = 1D;
    @ConfigDoc(value = "Renown for the first opening of a natural loot container.", impact = "Higher values make chests count for more.")
    double containerRenown = 0.25D;
    @ConfigDoc(value = "Ascensions that wait when no piece is eligible.", impact = "Higher values store more ascensions for later gear.")
    int reserveCap = 3;
    @ConfigDoc(value = "Whether the off hand and boots are tried before the main hand and chestplate.", impact = "On starts the search from the other end.")
    boolean reverseOrder = false;
  }
}
