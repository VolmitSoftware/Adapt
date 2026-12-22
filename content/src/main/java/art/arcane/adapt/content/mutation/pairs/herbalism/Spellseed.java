package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.herbalism.SpellseedData.Seed;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockFertilizeEvent;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.event.block.BlockGrowEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Enchanting, second ability: a single-enchantment book planted on farmland inside your growth aura
 * ripens into the same book one level higher while you stay near, paid for up front at the anvil's price minus a
 * discount.
 */
public final class Spellseed extends PairAbility<Spellseed.Config> {
  static final String CUE = "spellseed";
  static final int PLANT = 0;
  static final int GROW = 1;
  static final int RIPE = 2;
  static final int HARVEST = 3;
  /** The ripening task runs once a second; every run counts that much growth before the aura's speed-up. */
  static final long STEP_MILLIS = 1_000L;
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final Id CROP = Id.minecraft("torchflower_crop");
  private static final Id FLOWER = Id.minecraft("torchflower");
  private static final Id AIR = Id.minecraft("air");
  private static final int JOIN_SCAN_CHUNKS = 4;
  private final MutationStore.ChunkSlot<List<String>> stored = MutationStore.chunk(this, "seeds", DataCodecs.STRING_LIST, 8192);
  private final Map<String, Seed> seeds = new ConcurrentHashMap<>();
  private long runs;

  public Spellseed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("torchflower_seeds"));
    setInterval(STEP_MILLIS);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !seeds.isEmpty();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().growMillisByLevel, level), 0), 1);
    statLore(v, String.valueOf(byLevel(getConfig().maxPlantedByLevel, level)), 2);
  }

  @Override
  public void unregister() {
    for (Seed seed : List.copyOf(seeds.values())) {
      save(seed.world, seed.chunkX(), seed.chunkZ());
    }
    seeds.clear();
    super.unregister();
  }

  /** Planted books standing in loaded chunks, for tests and tooling. */
  int planted() {
    return seeds.size();
  }

  @Nullable Seed seedAt(@Nullable BlockRef block) {
    return block == null ? null : seeds.get(Seed.key(block.world().uid(), block.x(), block.y(), block.z()));
  }

  /** The seed standing on {@code block} when it is its farmland. */
  private @Nullable Seed seedOver(BlockRef block) {
    return seedAt(block.relative(0, 1, 0));
  }

  private static boolean isBook(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && ENCHANTED_BOOK.equals(item.type()) && item.storedEnchantments().size() == 1;
  }

  /** The one enchantment of a plantable book, or null: it must not be a curse nor at its vanilla maximum. */
  private static @Nullable Id plantable(ItemRef book) {
    Id enchantment = book.storedEnchantments().keySet().iterator().next();
    int level = book.storedEnchantments().get(enchantment);
    int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
    return enchantment.path().endsWith("_curse") || level >= max || level < 1 ? null : enchantment;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef clicked = e.clickedBlock();
    PlayerRef player = e.player();
    if (clicked == null || !FARMLAND.equals(clicked.type())) {
      return;
    }
    if (e.action() == InteractAction.PHYSICAL) {
      if (seedOver(clicked) != null) {
        e.setCancelled(true);
      }
      return;
    }
    Hand hand = e.hand();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || hand == null || getActiveLevel(player) <= 0
        || !isBook(player.inventory().hand(hand)) || seedOver(clicked) != null) {
      return;
    }
    e.setCancelled(true);
    fire(player, null, clicked.location(), false, new Plant(clicked, hand));
  }

  @Override
  public Outcome run(BlockUse use) {
    Plant plant = context(Plant.class);
    return plant == null ? Outcome.MISSED : plant(use.player(), use.level(), plant);
  }

  private Outcome plant(PlayerRef player, int level, Plant plant) {
    ItemRef held = player.inventory().hand(plant.hand());
    Id enchantment = isBook(held) ? plantable(held) : null;
    HerbalismGrowthPulses.Aura aura = HerbalismGrowthPulses.aura(player);
    BlockRef farmland = plant.farmland();
    BlockRef above = farmland.relative(0, 1, 0);
    if (enchantment == null || aura == null || !above.isAir() || !canBlockPlace(player, above.location())
        || farmland.center().position().distance(aura.center().position()) > aura.radius()
        || owned(player) >= byLevel(getConfig().maxPlantedByLevel, level)) {
      return Outcome.MISSED;
    }
    int cost = Math.max(0, SpellseedData.anvilCost(enchantment, held.storedEnchantments().get(enchantment) + 1,
        getConfig().anvilMultipliers, getConfig().defaultAnvilMultiplier) - byLevel(getConfig().levelDiscountByLevel, level));
    if (player.level() < cost) {
      return Outcome.MISSED;
    }
    ItemRef book = held.copy();
    book.setAmount(1);
    Seed seed = new Seed(farmland.world().uid(), above.x(), above.y(), above.z(), player.uuid(), book, 0L, false);
    List<String> lines = new ArrayList<>(stored.get(farmland.world(), seed.chunkX(), seed.chunkZ()) == null ? List.of()
        : stored.get(farmland.world(), seed.chunkX(), seed.chunkZ()));
    lines.add(SpellseedData.encode(seed));
    if (!stored.set(farmland.world(), seed.chunkX(), seed.chunkZ(), lines)) {
      return Outcome.MISSED;
    }
    seeds.put(seed.key(), seed);
    above.setType(CROP, false);
    player.giveExpLevels(-cost);
    ItemRef rest = held.copy();
    rest.setAmount(held.amount() - 1);
    player.inventory().setHand(plant.hand(), rest.amount() <= 0 ? AdaptApi.platform().host().items().empty() : rest);
    addStat(player, "herbalism.spellseed.planted", 1);
    cue(above.location(), PLANT, 0D, player);
    return Outcome.QUIET;
  }

  private int owned(PlayerRef player) {
    int count = 0;
    for (Seed seed : seeds.values()) {
      count += seed.owner.equals(player.uuid()) ? 1 : 0;
    }
    return count;
  }

  @Override
  public void onTick() {
    runs++;
    boolean saving = runs % Math.max(1, getConfig().saveEverySeconds) == 0;
    for (Seed seed : List.copyOf(seeds.values())) {
      WorldRef world = AdaptApi.platform().host().world(seed.world);
      if (world == null || !world.isChunkLoaded(seed.chunkX(), seed.chunkZ())) {
        continue;
      }
      BlockRef block = seed.block(world);
      if (!CROP.equals(block.type()) && !FLOWER.equals(block.type())) {
        destroyed(seed, world);
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(seed.owner);
      if (owner != null && !seed.ripe) {
        ripen(seed, owner, block);
      }
      if (saving) {
        save(seed.world, seed.chunkX(), seed.chunkZ());
      }
    }
  }

  private void ripen(Seed seed, PlayerRef owner, BlockRef block) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !owner.world().uid().equals(seed.world)
        || owner.location().position().distance(block.center().position()) > getConfig().ownerRange) {
      return;
    }
    double speed = 1D;
    HerbalismGrowthPulses.Aura aura = HerbalismGrowthPulses.aura(owner);
    if (aura != null && block.center().position().distance(aura.center().position()) <= aura.radius()) {
      speed += aura.growthScale() * getConfig().auraSpeedPerStage;
    }
    long need = byLevel(getConfig().growMillisByLevel, level);
    seed.progress += Math.round(STEP_MILLIS * speed);
    seed.ripe = seed.progress >= need;
    boolean half = seed.progress * 2L >= need;
    Runnable mark = () -> mark(seed, block, half);
    if (!AdaptApi.scheduler().owns(block.location())) {
      AdaptApi.scheduler().runAt(block.location(), mark);
    } else {
      mark.run();
    }
    if (seed.ripe) {
      save(seed.world, seed.chunkX(), seed.chunkZ());
      cue(block.location(), RIPE, 1D, owner);
    } else if (runs % Math.max(1, getConfig().glyphEverySeconds) == 0) {
      cue(block.location(), GROW, (double) seed.progress / need, owner);
    }
  }

  /** Shows the seed's stage on its marker: a sprout, a taller sprout from halfway, a torchflower once ripe. */
  private void mark(Seed seed, BlockRef block, boolean half) {
    if (seed.ripe) {
      if (!FLOWER.equals(block.type())) {
        block.setType(FLOWER, false);
      }
    } else if (CROP.equals(block.type()) && half && block.state().age() < 1) {
      block.setState(block.state().with("age", "1"), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    BlockRef block = e.block();
    Seed seed = seedAt(block);
    boolean base = false;
    if (seed == null) {
      seed = seedOver(block);
      base = seed != null;
    }
    if (seed == null || e.isCancelled()) {
      return;
    }
    if (!seed.owner.equals(e.player().uuid())) {
      e.setCancelled(true);
      return;
    }
    e.setDropItems(false);
    BlockRef marker = base ? block.relative(0, 1, 0) : block;
    harvest(seed, marker, e.player());
  }

  private void harvest(Seed seed, BlockRef marker, PlayerRef player) {
    ItemRef out = seed.book.copy();
    int level = getActiveLevel(player);
    if (seed.ripe && level > 0) {
      Id enchantment = out.storedEnchantments().keySet().iterator().next();
      int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
      out.setStoredEnchantment(enchantment, Math.min(max, out.storedEnchantments().get(enchantment) + 1));
    }
    forget(seed);
    marker.setType(AIR, false);
    marker.world().dropItem(marker.center().position(), out);
    addStat(player, "herbalism.spellseed.harvested", seed.ripe ? 1 : 0);
    cue(marker.location(), HARVEST, 1D, player);
  }

  /** Something other than the owner took the marker away: the planted book falls out, held for its owner. */
  private void destroyed(Seed seed, WorldRef world) {
    forget(seed);
    BlockRef block = seed.block(world);
    world.dropItem(block.center().position(), seed.book.copy(), (ItemEntityRef item) -> {
      item.setOwner(seed.owner);
      AdaptApi.scheduler().runEntity(item, () -> item.setOwner(null), getConfig().orphanLockMillis / 50L);
    });
  }

  private void forget(Seed seed) {
    seeds.remove(seed.key());
    save(seed.world, seed.chunkX(), seed.chunkZ());
  }

  /** Writes the chunk's seeds, or clears the record when none stand there. */
  private void save(UUID worldId, int chunkX, int chunkZ) {
    WorldRef world = AdaptApi.platform().host().world(worldId);
    if (world == null) {
      return;
    }
    List<String> lines = new ArrayList<>();
    for (Seed seed : seeds.values()) {
      if (seed.world.equals(worldId) && seed.chunkX() == chunkX && seed.chunkZ() == chunkZ) {
        lines.add(SpellseedData.encode(seed));
      }
    }
    stored.set(world, chunkX, chunkZ, lines.isEmpty() ? null : lines);
  }

  private void scan(WorldRef world, int chunkX, int chunkZ) {
    if (!world.isChunkLoaded(chunkX, chunkZ)) {
      return;
    }
    List<String> lines = stored.get(world, chunkX, chunkZ);
    for (String line : lines == null ? List.<String>of() : lines) {
      Seed seed = SpellseedData.decode(world.uid(), line);
      if (seed != null) {
        seeds.putIfAbsent(seed.key(), seed);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    int chunkX = e.chunk().x();
    int chunkZ = e.chunk().z();
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      save(e.world().uid(), chunkX, chunkZ);
      seeds.values().removeIf((Seed seed) -> seed.world.equals(e.world().uid()) && seed.chunkX() == chunkX && seed.chunkZ() == chunkZ);
    } else {
      scan(e.world(), chunkX, chunkZ);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    WorldRef world = e.player().world();
    int chunkX = e.player().location().blockX() >> 4;
    int chunkZ = e.player().location().blockZ() >> 4;
    for (int dx = -JOIN_SCAN_CHUNKS; dx <= JOIN_SCAN_CHUNKS; dx++) {
      for (int dz = -JOIN_SCAN_CHUNKS; dz <= JOIN_SCAN_CHUNKS; dz++) {
        scan(world, chunkX + dx, chunkZ + dz);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    for (Seed seed : List.copyOf(seeds.values())) {
      if (seed.owner.equals(e.player().uuid())) {
        save(seed.world, seed.chunkX(), seed.chunkZ());
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockGrowEvent e) {
    if (seedAt(e.block()) != null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockFertilizeEvent e) {
    if (seedAt(e.block()) != null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockFromToEvent e) {
    if (seedAt(e.toBlock()) != null || seedOver(e.toBlock()) != null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    for (BlockRef moved : e.blocks()) {
      if (seedAt(moved) != null || seedOver(moved) != null) {
        e.setCancelled(true);
        return;
      }
    }
  }

  private void cue(Loc at, int phase, double progress, PlayerRef player) {
    HerbalismFidelity.cue(this, at, CUE, FxArgs.builder().integer("phase", phase).number("progress", progress).build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.particle(Particles.ENCHANT, phase == HARVEST ? 12 : 4, 0D, 0.5D, 0D, 0.3D, 0.4D);
          if (phase == PLANT) {
            fx.sound(Sounds.ITEM_CROP_PLANT, 0.7F, 1F);
          } else if (phase == RIPE) {
            fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.4F);
          } else if (phase == HARVEST) {
            fx.chord(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.3F, Sounds.BLOCK_CROP_BREAK, 0.7F, 1F);
          }
        });
  }

  private record Plant(BlockRef farmland, Hand hand) {
  }

  @ConfigDescription("An enchanted book planted on farmland in your growth aura ripens into the same book one level higher.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth time of a planted book at levels 1, 2 and 3, in milliseconds, before the aura's speed-up.", impact = "Lower values ripen books sooner.")
    long[] growMillisByLevel = {720_000L, 540_000L, 360_000L};
    @ConfigDoc(value = "Levels taken off the anvil price of planting at levels 1, 2 and 3.", impact = "Higher values make planting cheaper.")
    int[] levelDiscountByLevel = {1, 2, 3};
    @ConfigDoc(value = "Books you can have planted at once at levels 1, 2 and 3.", impact = "Higher values let you grow more books together.")
    int[] maxPlantedByLevel = {1, 2, 3};
    @ConfigDoc(value = "How near the planter must stay for a book to grow, in blocks.", impact = "Higher values let you wander farther.")
    double ownerRange = 64D;
    @ConfigDoc(value = "Extra growth speed for each growth stage per sample the aura gives, while the seed stands inside it.", impact = "Higher values let the aura ripen books faster.")
    double auraSpeedPerStage = 1D;
    @ConfigDoc(value = "Seconds between saves of a planted book's progress.", impact = "Lower values lose less growth to a crash.")
    int saveEverySeconds = 30;
    @ConfigDoc(value = "Seconds between glyph puffs over a growing book.", impact = "Lower values show growth more often.")
    int glyphEverySeconds = 3;
    @ConfigDoc(value = "How long the planted book stays locked to its owner after something else destroys the sprout, in milliseconds.", impact = "Higher values give the owner longer to collect it.")
    long orphanLockMillis = 300_000L;
    @ConfigDoc(value = "Anvil multiplier for an enchantment not in the list below.", impact = "Higher values make unlisted books cost more to plant.")
    int defaultAnvilMultiplier = 2;
    @ConfigDoc(value = "The anvil's book multiplier per enchantment, as path=multiplier.", impact = "Higher values make that enchantment cost more to plant.")
    List<String> anvilMultipliers = new ArrayList<>(List.of("protection=1", "fire_protection=1", "feather_falling=1",
        "blast_protection=2", "projectile_protection=1", "thorns=4", "respiration=2", "aqua_affinity=2", "depth_strider=2",
        "sharpness=1", "smite=1", "bane_of_arthropods=1", "knockback=1", "fire_aspect=2", "looting=2", "sweeping_edge=2",
        "efficiency=1", "silk_touch=4", "unbreaking=1", "fortune=2", "power=1", "punch=2", "flame=2", "infinity=4",
        "luck_of_the_sea=2", "lure=2", "loyalty=1", "impaling=2", "riptide=2", "channeling=4", "multishot=2", "piercing=1",
        "quick_charge=1", "soul_speed=4", "swift_sneak=4", "mending=2", "frost_walker=2", "density=1", "breach=2",
        "wind_burst=2", "lunge=2"));
  }
}
