package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBoonFood;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemHomeChest;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.mutation.pairs.ChunkTickets;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Golemancy leading Herbalism, second ability: while your food bar is low, the best food in your Harvesters' home
 * chests feeds you every ten seconds wherever you are, and Hungry Shield and Hungry Hippo count it as eaten.
 */
public final class LarderLink extends PairAbility<LarderLink.Config> {
  private static final String FIELD = ";";
  private static final int MOUTH_HEIGHT_TENTHS = 13;

  private final MutationStore.PlayerSlot<List<String>> index = MutationStore.player(this, "chests", DataCodecs.STRING_LIST, 4096);
  private final Golems.Cooldowns meals = new Golems.Cooldowns();

  public LarderLink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().foodByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().intervalMillis, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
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
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    refresh(player);
    if (player.foodLevel() < getConfig().belowFood && meals.ready(player.uuid(), AdaptApi.clock().millis())) {
      fire(player, null, player.location(), false);
    }
  }

  /** A Harvester that just filled its chest updates the index at once. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (Golems.runs(e.golem(), GolemCoreType.HARVESTER) && getActiveLevel(e.owner()) > 0) {
      remember(e.owner(), List.of(e.golem()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = AdaptApi.clock().millis();
    int need = Math.min(byLevel(getConfig().foodByLevel, use.level()), 20 - player.foodLevel());
    if (need <= 0 || !meals.take(player.uuid(), now, getConfig().intervalMillis)) {
      return Outcome.MISSED;
    }
    List<Chest> chests = chests(player);
    for (Chest chest : chests) {
      WorldRef world = AdaptApi.platform().host().world(chest.world());
      if (world == null) {
        continue;
      }
      if (feed(player, world, chest, need)) {
        HudStatus.cooldown(player, this, getConfig().intervalMillis);
        return Outcome.QUIET;
      }
      if (!world.isChunkLoaded(chest.x() >> 4, chest.z() >> 4)) {
        break;
      }
    }
    meals.clear();
    return Outcome.MISSED;
  }

  /**
   * Eats from one chest: where its chunk is loaded at once, else under a short ticket held only for this meal. True
   * when the player was fed.
   */
  private boolean feed(PlayerRef player, WorldRef world, Chest chest, int need) {
    int chunkX = chest.x() >> 4;
    int chunkZ = chest.z() >> 4;
    boolean ticketed = false;
    if (!world.isChunkLoaded(chunkX, chunkZ)) {
      if (!ChunkTickets.hold(world, chunkX, chunkZ, this)) {
        return false;
      }
      ticketed = true;
      world.loadChunkAsync(chunkX, chunkZ);
      if (!world.isChunkLoaded(chunkX, chunkZ)) {
        long wait = Math.max(1, getConfig().ticketTicks);
        if (!AdaptApi.scheduler().runGlobal(() -> ChunkTickets.release(world, chunkX, chunkZ, this, true), wait)) {
          ChunkTickets.release(world, chunkX, chunkZ, this, true);
        }
        return false;
      }
    }
    try {
      return eatFrom(player, world.blockAt(chest.x(), chest.y(), chest.z()), need);
    } finally {
      if (ticketed) {
        ChunkTickets.release(world, chunkX, chunkZ, this, true);
      }
    }
  }

  private boolean eatFrom(PlayerRef player, BlockRef block, int need) {
    if (!AdaptApi.scheduler().owns(block.location()) || !canAccessChest(player, block.location())) {
      return false;
    }
    InventoryRef inventory = block.container();
    ItemRef best = inventory == null ? null : best(inventory);
    if (best == null) {
      forget(player, block);
      return false;
    }
    Id food = best.type();
    int nutrition = HerbalismHungryHippo.nutrition(food);
    int wanted = (need + nutrition - 1) / nutrition;
    int taken = inventory.removeItem(food, wanted);
    if (taken <= 0) {
      return false;
    }
    int fed = Math.min(need, taken * nutrition);
    HerbalismBoonFood.eat(player, food, fed, fed);
    cue(player, food);
    remember(player, block, inventory);
    return true;
  }

  private void cue(PlayerRef player, Id food) {
    Loc mouth = player.location().add(0D, MOUTH_HEIGHT_TENTHS / 10D, 0D);
    cue(mouth, new FxCue(GolemancyDeclarations.CUE_LARDER_LINK, FxArgs.builder().id("food", food).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(AdaptApi.platform().host().items().create(food)), 6, 0D, 0D, 0D, 0.15D, 0.05D)
            .sound(Sounds.ENTITY_GENERIC_EAT, 0.5F, 1F));
  }

  /** The best food in the inventory by nutrition, or null when it holds none. */
  private static @Nullable ItemRef best(InventoryRef inventory) {
    ItemRef best = null;
    int most = 0;
    for (ItemRef item : inventory.contents()) {
      int nutrition = item == null || item.isEmpty() ? 0 : HerbalismHungryHippo.nutrition(item.type());
      if (nutrition > most) {
        most = nutrition;
        best = item;
      }
    }
    return best;
  }

  /** Records each golem's home chest, with its best food and food count, while its chunk is loaded. */
  private void refresh(PlayerRef player) {
    List<GolemHandle> harvesters = new ArrayList<>();
    for (GolemHandle golem : Golems.all(player.uuid())) {
      if (Golems.runs(golem, GolemCoreType.HARVESTER) && golem.state().homeChest() != null) {
        harvesters.add(golem);
      }
    }
    remember(player, harvesters);
  }

  private void remember(PlayerRef player, List<GolemHandle> golems) {
    for (GolemHandle golem : golems) {
      InventoryRef chest = GolemHomeChest.inventory(golem);
      GolemAnchor at = golem.state().homeChest();
      if (chest != null && at != null) {
        record(player, new Chest(at.world(), at.x(), at.y(), at.z(), best(chest) == null ? 0 : HerbalismHungryHippo.nutrition(best(chest).type()),
            count(chest)));
      }
    }
  }

  private void remember(PlayerRef player, BlockRef block, InventoryRef inventory) {
    ItemRef best = best(inventory);
    record(player, new Chest(block.world().uid(), block.x(), block.y(), block.z(), best == null ? 0 : HerbalismHungryHippo.nutrition(best.type()),
        count(inventory)));
  }

  private void forget(PlayerRef player, BlockRef block) {
    record(player, new Chest(block.world().uid(), block.x(), block.y(), block.z(), 0, 0));
  }

  private static int count(InventoryRef inventory) {
    int count = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && HerbalismHungryHippo.nutrition(item.type()) > 0) {
        count += item.amount();
      }
    }
    return count;
  }

  /** Stores the chest, replacing its earlier entry; a chest with no food leaves the index. */
  private void record(PlayerRef player, Chest chest) {
    List<Chest> all = new ArrayList<>(chests(player, true));
    all.removeIf((Chest known) -> known.same(chest));
    if (chest.count() > 0) {
      all.add(chest);
    }
    List<String> lines = new ArrayList<>();
    for (Chest known : all.subList(Math.max(0, all.size() - getConfig().mostChests), all.size())) {
      lines.add(known.encode());
    }
    index.set(player, lines);
  }

  /** The indexed chests that hold food, best food first. */
  private List<Chest> chests(PlayerRef player) {
    List<Chest> found = new ArrayList<>(chests(player, false));
    found.sort(Comparator.comparingInt(Chest::best).reversed());
    return found;
  }

  private List<Chest> chests(PlayerRef player, boolean all) {
    List<Chest> found = new ArrayList<>();
    for (String line : index.getOr(player, List::of)) {
      Chest chest = Chest.decode(line);
      if (chest != null && (all || chest.count() > 0)) {
        found.add(chest);
      }
    }
    return found;
  }

  private record Chest(UUID world, int x, int y, int z, int best, int count) {
    boolean same(Chest other) {
      return world.equals(other.world) && x == other.x && y == other.y && z == other.z;
    }

    String encode() {
      return world + FIELD + x + FIELD + y + FIELD + z + FIELD + best + FIELD + count;
    }

    static @Nullable Chest decode(String line) {
      String[] part = line.split(FIELD);
      if (part.length != 6) {
        return null;
      }
      try {
        return new Chest(UUID.fromString(part[0]), Integer.parseInt(part[1]), Integer.parseInt(part[2]), Integer.parseInt(part[3]),
            Integer.parseInt(part[4]), Integer.parseInt(part[5]));
      } catch (IllegalArgumentException error) {
        return null;
      }
    }
  }

  @ConfigDescription("While your food bar is low, food from your Harvesters' home chests feeds you wherever you are.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Food points and matching saturation you get each meal at levels 1, 2 and 3.", impact = "Higher values feed you more per meal and let Hungry Shield absorb more.")
    int[] foodByLevel = {4, 6, 8};
    @ConfigDoc(value = "Milliseconds between two meals.", impact = "Lower values refill faster and let Hungry Shield absorb more damage per minute.")
    long intervalMillis = 10_000L;
    @ConfigDoc(value = "Food level under which the link feeds you.", impact = "Higher values feed you sooner.")
    int belowFood = 18;
    @ConfigDoc(value = "Most home chests kept in your index.", impact = "Higher values remember more farms.")
    int mostChests = 32;
    @ConfigDoc(value = "Ticks a chunk loaded for one meal is held before it is let go when it did not load at once.", impact = "Higher values give slow chunks longer to load.")
    int ticketTicks = 40;
  }
}
