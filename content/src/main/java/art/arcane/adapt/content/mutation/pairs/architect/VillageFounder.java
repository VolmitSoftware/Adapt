package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.MerchantPort;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryVillagerAtt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerTradeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Discovery, third ability: a villager whose bed and workstation you placed treats you as its
 * founder. Its offers to you are priced as Hero of the Village would price them, written into the offers with no effect
 * on you, and once you have traded with it, it restocks a few extra times during its work hours. Villagers have no
 * memory port yet, so the bed is the nearest bed to the villager and the workstation the nearest one beside it.
 */
public final class VillageFounder extends PairAbility<VillageFounder.Config> {
  private static final Id VILLAGER = Id.minecraft("villager");
  private static final String BED = "_bed";
  private static final long DAY_TICKS = 24_000L;
  private final Map<UUID, Opened> opened = playerState();
  private final Map<UUID, Trade> traded = new ConcurrentHashMap<>();
  private volatile Subscription prices = Subscription.NONE;

  public VillageFounder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
    setInterval(getConfig().restockCheckMillis);
  }

  /** The founder's villager whose trades were just opened. */
  private record Greeted(EntityRef villager) {
  }

  /** A trade window the founder just opened. */
  private record Opened(UUID villager, int level, long until) {
  }

  /**
   * A founder's villager: who founded it, how many extra restocks it had today, when it last restocked, and whether
   * the founder has traded with it since.
   */
  private record Trade(EntityRef villager, UUID founder, long day, int restocks, long lastRestock, boolean used) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heroAmplifierByLevel, level) + 1, 1);
    statLore(v, byLevel(getConfig().restocksByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    subscribe();
  }

  @Override
  public void unregister() {
    prices.cancel();
    prices = Subscription.NONE;
    traded.clear();
    super.unregister();
  }

  private void subscribe() {
    MerchantPort merchants = MerchantPort.current();
    if (prices == Subscription.NONE && merchants.available()) {
      prices = merchants.onPrices(this::priced);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    EntityRef villager = e.clicked();
    if (e.isCancelled() || e.hand() != Hand.MAIN_HAND || !VILLAGER.equals(villager.type()) || getActiveLevel(player) <= 0
        || !bonded(player, villager)) {
      return;
    }
    subscribe();
    fire(player, null, villager.location(), false, new Greeted(villager));
  }

  @Override
  public Outcome run(BlockUse use) {
    Greeted greeted = context(Greeted.class);
    if (greeted == null) {
      return Outcome.MISSED;
    }
    EntityRef villager = greeted.villager();
    PlayerRef player = use.player();
    opened.put(player.uuid(), new Opened(villager.uuid(), use.level(), AdaptApi.clock().millis() + getConfig().openMillis));
    cue(villager.location(), new FxCue(ArchitectDeclarations.Cues.VILLAGE_FOUNDER, FxArgs.builder()
            .number("height", getConfig().cueHeight).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.only(player).particle(Particles.HAPPY_VILLAGER, 5, 0D, getConfig().cueHeight, 0D,
            0.3D, 0D).sound(Sounds.ENTITY_VILLAGER_YES, 0.4F, 1.0F));
    addStat(player, "architect.village-founder.opened", 1);
    return Outcome.QUIET;
  }

  /** The price hook: hero prices on the founder's own villager, never below one item. */
  int priced(PlayerRef trader, EntityRef merchant, ItemRef result, int baseCost, int specialPrice) {
    Opened open = opened.get(trader.uuid());
    if (open == null || !open.villager().equals(merchant.uuid()) || AdaptApi.clock().millis() > open.until()) {
      return specialPrice;
    }
    int amplifier = byLevel(getConfig().heroAmplifierByLevel, open.level());
    return Math.max(1 - baseCost, specialPrice - DiscoveryVillagerAtt.heroDiscount(baseCost, amplifier));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTradeEvent e) {
    PlayerRef player = e.player();
    EntityRef villager = e.merchant();
    Opened open = opened.get(player.uuid());
    if (e.isCancelled() || open == null || !open.villager().equals(villager.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    long day = villager.world().fullTime() / DAY_TICKS;
    Trade before = traded.get(villager.uuid());
    traded.put(villager.uuid(), before != null && before.day() == day
        ? new Trade(villager, player.uuid(), day, before.restocks(), before.lastRestock(), true)
        : new Trade(villager, player.uuid(), day, 0, 0L, true));
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (Trade trade : List.copyOf(traded.values())) {
      EntityRef villager = trade.villager();
      if (!villager.isValid() || villager.isDead()) {
        traded.remove(villager.uuid(), trade);
        continue;
      }
      AdaptApi.scheduler().runEntity(villager, () -> restock(trade, now));
    }
  }

  /** One extra restock for a founder's villager at its workstation in work hours, under the day's cap. */
  void restock(Trade trade, long now) {
    EntityRef villager = trade.villager();
    PlayerRef founder = AdaptApi.platform().host().player(trade.founder());
    WorldRef world = villager.world();
    long day = world.fullTime() / DAY_TICKS;
    if (day != trade.day()) {
      traded.remove(villager.uuid(), trade);
      return;
    }
    long time = world.time();
    if (!trade.used() || founder == null || getActiveLevel(founder) <= 0 || time < getConfig().workStartTick || time >= getConfig().workEndTick
        || now - trade.lastRestock() < getConfig().restockGapMillis
        || trade.restocks() >= byLevel(getConfig().restocksByLevel, getActiveLevel(founder)) - getConfig().vanillaRestocks
        || jobSite(founder, villager) == null || bed(founder, villager) == null) {
      return;
    }
    if (MerchantPort.current().restock(villager)) {
      traded.replace(villager.uuid(), trade, new Trade(villager, trade.founder(), day, trade.restocks() + 1, now, false));
      addStat(founder, "architect.village-founder.restocks", 1);
    }
  }

  /** How many extra restocks the villager has had today, for the founder's checks. */
  int restocksToday(EntityRef villager) {
    Trade trade = traded.get(villager.uuid());
    return trade == null ? 0 : trade.restocks();
  }

  /** Whether both the nearest bed and a workstation beside the villager are the player's own placements. */
  boolean bonded(PlayerRef player, EntityRef villager) {
    return jobSite(player, villager) != null && bed(player, villager) != null;
  }

  private @Nullable BlockRef jobSite(PlayerRef player, EntityRef villager) {
    int reach = getConfig().jobSiteReach;
    BlockRef feet = villager.world().blockAt(villager.location());
    for (int dy = -1; dy <= 1; dy++) {
      for (int dx = -reach; dx <= reach; dx++) {
        for (int dz = -reach; dz <= reach; dz++) {
          BlockRef block = feet.relative(dx, dy, dz);
          if (getConfig().workstations.contains(block.type().toString()) && ownedBy(block, player)) {
            return block;
          }
        }
      }
    }
    return null;
  }

  /** The nearest bed to the villager when the player placed it; null when it is someone else's or there is none. */
  private @Nullable BlockRef bed(PlayerRef player, EntityRef villager) {
    int reach = getConfig().bedReach;
    int reachY = getConfig().bedReachY;
    BlockRef feet = villager.world().blockAt(villager.location());
    BlockRef nearest = null;
    int best = Integer.MAX_VALUE;
    for (int dy = -reachY; dy <= reachY; dy++) {
      for (int dx = -reach; dx <= reach; dx++) {
        for (int dz = -reach; dz <= reach; dz++) {
          int distance = (dx * dx) + (dy * dy) + (dz * dz);
          if (distance < best) {
            BlockRef block = feet.relative(dx, dy, dz);
            if (block.type().path().endsWith(BED)) {
              nearest = block;
              best = distance;
            }
          }
        }
      }
    }
    if (nearest == null) {
      return null;
    }
    List<BlockRef> halves = new ArrayList<>(List.of(nearest));
    for (BlockRef side : List.of(nearest.relative(1, 0, 0), nearest.relative(-1, 0, 0), nearest.relative(0, 0, 1),
        nearest.relative(0, 0, -1))) {
      if (side.type().equals(nearest.type())) {
        halves.add(side);
      }
    }
    for (BlockRef half : halves) {
      if (ownedBy(half, player)) {
        return nearest;
      }
    }
    return null;
  }

  private static boolean ownedBy(BlockRef block, PlayerRef player) {
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    return mark != null && mark.owner().equals(player.uuid());
  }

  @ConfigDescription("Villagers whose bed and workstation you placed give you hero prices and restock more often.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hero of the Village amplifier your prices match at levels 1, 2 and 3; 2 is Hero III.", impact = "Higher values cut prices further.")
    int[] heroAmplifierByLevel = {2, 3, 4};
    @ConfigDoc(value = "Restocks a work day your villagers get at levels 1, 2 and 3, vanilla's included.", impact = "Higher values refill trades more often.")
    int[] restocksByLevel = {3, 3, 4};
    @ConfigDoc(value = "Restocks a work day vanilla already gives.", impact = "Match it to the server's villager rules.")
    int vanillaRestocks = 2;
    @ConfigDoc(value = "Milliseconds between checks for an extra restock.", impact = "Lower values restock sooner after trading at more cost.")
    long restockCheckMillis = 10_000L;
    @ConfigDoc(value = "Least milliseconds between two extra restocks of one villager.", impact = "Lower values let restocks come closer together.")
    long restockGapMillis = 60_000L;
    @ConfigDoc(value = "Time of day in ticks villagers start work.", impact = "Matches vanilla's work schedule.")
    long workStartTick = 2_000L;
    @ConfigDoc(value = "Time of day in ticks villagers stop work.", impact = "Matches vanilla's work schedule.")
    long workEndTick = 9_000L;
    @ConfigDoc(value = "Milliseconds a trade window you open keeps your prices for the price hook.", impact = "Rarely needs changing.")
    long openMillis = 2_000L;
    @ConfigDoc(value = "Blocks from a villager its workstation may stand.", impact = "Higher values accept a workstation farther away.")
    int jobSiteReach = 2;
    @ConfigDoc(value = "Blocks across from a villager the nearest bed is looked for.", impact = "Higher values find beds farther away at more cost.")
    int bedReach = 8;
    @ConfigDoc(value = "Blocks up and down from a villager the nearest bed is looked for.", impact = "Higher values find beds on other floors at more cost.")
    int bedReachY = 3;
    @ConfigDoc(value = "Blocks above the villager's feet the greeting shows.", impact = "Visual only.")
    double cueHeight = 2.1D;
    @ConfigDoc(value = "Job-site blocks a villager can work at.", impact = "Adding a block lets it count as a workstation.")
    List<String> workstations = new ArrayList<>(List.of("minecraft:composter", "minecraft:lectern", "minecraft:barrel",
        "minecraft:smoker", "minecraft:blast_furnace", "minecraft:brewing_stand", "minecraft:cartography_table",
        "minecraft:fletching_table", "minecraft:grindstone", "minecraft:loom", "minecraft:smithing_table",
        "minecraft:stonecutter", "minecraft:cauldron", "minecraft:water_cauldron", "minecraft:lava_cauldron",
        "minecraft:powder_snow_cauldron"));
  }
}
