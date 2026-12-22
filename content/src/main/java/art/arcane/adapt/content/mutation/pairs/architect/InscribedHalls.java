package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.Enclosures;
import art.arcane.adapt.content.mutation.pairs.KillRules;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Enchanting, third ability: an enchanted book bound into a lectern you placed inside a room you built
 * gives the whole hall its enchantment, for you, your pets and the players allowed to build at the lectern.
 */
public final class InscribedHalls extends PairAbility<InscribedHalls.Config> {
  private static final Id LECTERN = Id.minecraft("lectern");
  private static final Id THORNS_DAMAGE = Id.minecraft("thorns");
  private static final BlockFace[] SEEDS = {BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  /** Book enchantments that do something in a hall; every other enchantment is refused. */
  static final Set<String> HALL_ENCHANTS = Set.of("protection", "fire_protection", "blast_protection", "projectile_protection",
      "feather_falling", "respiration", "efficiency", "unbreaking", "thorns", "swift_sneak", "soul_speed");
  private final MutationStore.WorldSlot<List<String>> store = MutationStore.world(this, "halls", DataCodecs.STRING_LIST, 65_536);
  private final Map<String, InscribedHall> halls = new ConcurrentHashMap<>();
  private final Map<String, Set<String>> shellIndex = new ConcurrentHashMap<>();
  private final Set<UUID> loadedWorlds = ConcurrentHashMap.newKeySet();
  private final Set<String> refilling = ConcurrentHashMap.newKeySet();

  public InscribedHalls(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lectern"));
    setInterval(getConfig().refreshMillis);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    halls.clear();
    shellIndex.clear();
    loadedWorlds.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int width = byLevel(getConfig().hallWidthByLevel, level);
    statLore(v, width + " x " + width + " x " + byLevel(getConfig().hallHeightByLevel, level), 1);
    statLore(v, byLevel(getConfig().booksPerHallByLevel, level), 2);
    statLore(v, byLevel(getConfig().hallsByLevel, level), 3);
  }

  private record Bind(BlockRef lectern, @Nullable Enclosures.Room room) {
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef lectern = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || lectern == null || !LECTERN.equals(lectern.type())
        || !player.isSneaking() || hallEnchants(e.item()).isEmpty()) {
      return;
    }
    int level = getActiveLevel(player);
    OwnedPlacements.Mark mark = level > 0 ? OwnedPlacements.at(lectern) : null;
    if (mark == null || !mark.owner().equals(player.uuid())) {
      return;
    }
    e.setUseBlock(UseResult.DENY);
    e.setUseItem(UseResult.DENY);
    load(lectern.world());
    InscribedHall hall = halls.get(InscribedHall.key(lectern));
    if (hall != null) {
      fire(player, null, lectern.center(), false, new Bind(lectern, null));
      return;
    }
    BlockRef seed = seed(lectern);
    if (seed == null || owned(player.uuid()) >= byLevel(getConfig().hallsByLevel, level) || !refilling.add(InscribedHall.key(lectern))) {
      return;
    }
    Enclosures.find(player, seed, rules(level)).thenAccept((Enclosures.Room room) -> {
      refilling.remove(InscribedHall.key(lectern));
      if (room != null && fits(room, level, player.uuid())) {
        fire(player, null, lectern.center(), false, new Bind(lectern, room));
      }
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    Bind bind = context(Bind.class);
    PlayerRef player = use.player();
    ItemRef book = player.inventory().mainHand();
    Map<Id, Integer> enchants = hallEnchants(book);
    if (bind == null || enchants.isEmpty() || !LECTERN.equals(bind.lectern().type())) {
      return Outcome.MISSED;
    }
    String key = InscribedHall.key(bind.lectern());
    InscribedHall hall = halls.get(key);
    if (hall == null && bind.room() != null) {
      hall = new InscribedHall(player.uuid(), bind.lectern(), bind.room().bounds(), new ArrayList<>());
    }
    if (hall == null || hall.books.size() >= byLevel(getConfig().booksPerHallByLevel, use.level())) {
      return Outcome.MISSED;
    }
    hall.books.add(Map.copyOf(book.storedEnchantments()));
    halls.put(key, hall);
    if (!save(bind.lectern().world())) {
      hall.books.removeLast();
      if (hall.books.isEmpty()) {
        halls.remove(key);
      }
      return Outcome.MISSED;
    }
    book.setAmount(book.amount() - 1);
    player.inventory().setMainHand(book.amount() <= 0 ? null : book);
    if (bind.room() != null) {
      index(hall, bind.room());
    }
    addStat(player, "architect.inscribed-halls.books-bound", 1);
    Box bounds = hall.bounds;
    Vec3 half = new Vec3(bounds.widthX() / 2D, bounds.height() / 2D, bounds.widthZ() / 2D);
    cue(bind.lectern().center().add(0D, 0.5D, 0D), new FxCue(ArchitectDeclarations.Cues.INSCRIBED_HALLS,
            FxArgs.builder().text("mode", "bind").vector("half", half).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.ENCHANT, 16, 1.2D)
            .sound(Id.minecraft("block.enchantment_table.use"), 0.8F, 1.0F));
    return Outcome.QUIET;
  }

  /** The book's stored enchantments a hall can carry; empty for any other item. */
  static Map<Id, Integer> hallEnchants(@Nullable ItemRef book) {
    if (book == null || book.isEmpty() || !EnchantingBooks.ENCHANTED_BOOK.equals(book.type())) {
      return Map.of();
    }
    Map<Id, Integer> kept = new LinkedHashMap<>();
    book.storedEnchantments().forEach((Id enchant, Integer level) -> {
      if (HALL_ENCHANTS.contains(enchant.path()) && level != null && level > 0) {
        kept.put(enchant, level);
      }
    });
    return kept;
  }

  private Enclosures.Rules rules(int level) {
    int width = byLevel(getConfig().hallWidthByLevel, level);
    return new Enclosures.Rules(width * width * byLevel(getConfig().hallHeightByLevel, level), getConfig().fillCellsPerTick, true);
  }

  private boolean fits(Enclosures.Room room, int level, UUID owner) {
    Box bounds = room.bounds();
    int width = byLevel(getConfig().hallWidthByLevel, level);
    int owned = room.shellByOwner().getOrDefault(owner, 0);
    return bounds.widthX() <= width && bounds.widthZ() <= width && bounds.height() <= byLevel(getConfig().hallHeightByLevel, level)
        && !room.shell().isEmpty() && owned >= room.shell().size() * getConfig().ownedShellShare;
  }

  private int owned(UUID player) {
    for (WorldRef world : AdaptApi.platform().host().worlds()) {
      load(world);
    }
    int count = 0;
    for (InscribedHall hall : halls.values()) {
      count += hall.owner.equals(player) ? 1 : 0;
    }
    return count;
  }

  private static @Nullable BlockRef seed(BlockRef lectern) {
    for (BlockFace face : SEEDS) {
      BlockRef next = lectern.relative(face);
      if (next.isPassable() && !next.isLiquid()) {
        return next;
      }
    }
    return null;
  }

  // Effects, every refreshMillis, run on the lectern's region.

  @Override
  public void onTick() {
    for (InscribedHall hall : List.copyOf(halls.values())) {
      WorldRef world = hall.lectern.world();
      if (world.isChunkLoaded(hall.lectern.x() >> 4, hall.lectern.z() >> 4)) {
        AdaptApi.scheduler().runAt(hall.lectern.location(), () -> pulse(hall));
      }
    }
  }

  private void pulse(InscribedHall hall) {
    if (!LECTERN.equals(hall.lectern.type())) {
      end(hall);
      return;
    }
    if (!hall.indexed) {
      refill(hall);
      return;
    }
    if (!hall.active) {
      return;
    }
    Map<String, Integer> enchants = hall.enchants();
    int ticks = (int) (getConfig().refreshMillis / 50L) + getConfig().effectSlackTicks;
    int thorns = enchants.getOrDefault("thorns", 0);
    PlayerRef owner = AdaptApi.platform().host().player(hall.owner);
    boolean ownerInside = false;
    for (EntityRef entity : hall.lectern.world().entitiesIn(hall.bounds, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (trusted(hall, living)) {
        ownerInside |= living.uuid().equals(hall.owner);
        AdaptApi.scheduler().runEntity(living, () -> InscribedHall.give(living, enchants, ticks));
      } else if (thorns > 0 && WitchsShelf.hostile(living) && InscribedHall.touchesWall(hall, living)) {
        KillRules.barren(living, hall.owner, getId(), 0L, true);
        double damage = Math.min(thorns, getConfig().thornsDamageCap);
        if (owner != null && owner.isOnline()) {
          AdaptApi.scheduler().runEntity(living, () -> AbilityDamage.dealAs(living, damage, THORNS_DAMAGE, owner));
        } else {
          AdaptApi.scheduler().runEntity(living, () -> living.damage(damage, THORNS_DAMAGE));
        }
      }
    }
    if (ownerInside && owner != null) {
      cue(hall.lectern.center().add(0D, 0.6D, 0D), new FxCue(ArchitectDeclarations.Cues.INSCRIBED_HALLS,
              FxArgs.builder().text("mode", "drift").build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback.burst(Particles.ENCHANT, 2, 0.4D));
    }
  }

  /** The owner, the owner's pets, and players the protection plugin lets build at the lectern. */
  private boolean trusted(InscribedHall hall, LivingRef living) {
    if (living.uuid().equals(hall.owner) || TamePets.isOwnedPet(living, hall.owner)) {
      return true;
    }
    return living instanceof PlayerRef player && canBlockPlace(player, hall.lectern.location())
        && ProtectionProbes.attemptBlockPlaceProbe(player, hall.lectern);
  }

  private @Nullable InscribedHall hallAt(Vec3 point, UUID world, String enchant) {
    for (InscribedHall hall : halls.values()) {
      if (hall.active && hall.lectern.world().uid().equals(world) && hall.bounds.expand(1D).contains(point)
          && hall.enchants().containsKey(enchant)) {
        return hall;
      }
    }
    return null;
  }

  // InscribedHall enchantments that act through events.

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef living) || halls.isEmpty()
        || (e.cause() != DamageCause.FALL && e.cause() != DamageCause.PROJECTILE)) {
      return;
    }
    Vec3 at = living.location().position();
    InscribedHall hall = hallAt(at, living.world().uid(), e.cause() == DamageCause.FALL ? "feather_falling" : "projectile_protection");
    if (hall == null || !trusted(hall, living)) {
      return;
    }
    if (e.cause() == DamageCause.FALL) {
      e.setCancelled(true);
    } else {
      e.setDamage(e.damage() * getConfig().projectileDamageShare);
    }
  }

  /** Blast Protection spares the owner's blocks from mob explosions; TNT a player lit and End crystals still break them. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    if (e.isCancelled() || halls.isEmpty() || InscribedHall.playerExplosive(e.entity())) {
      return;
    }
    UUID world = e.location().world().uid();
    e.blocks().removeIf((BlockRef block) -> {
      InscribedHall hall = hallAt(block.center().position(), world, "blast_protection");
      OwnedPlacements.Mark mark = hall == null ? null : OwnedPlacements.at(block);
      return mark != null && mark.owner().equals(hall.owner);
    });
  }

  /** Unbreaking keeps mobs from changing the owner's blocks in the hall. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    if (e.isCancelled() || halls.isEmpty() || e.entity() instanceof PlayerRef) {
      return;
    }
    BlockRef block = e.block();
    InscribedHall hall = hallAt(block.center().position(), block.world().uid(), "unbreaking");
    OwnedPlacements.Mark mark = hall == null ? null : OwnedPlacements.at(block);
    if (mark != null && mark.owner().equals(hall.owner)) {
      e.setCancelled(true);
    }
  }

  // The lectern and the shell.

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      changed(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled()) {
      changed(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPistonEvent e) {
    if (!e.isCancelled()) {
      for (BlockRef block : List.copyOf(e.blocks())) {
        changed(block);
        changed(block.relative(e.movement()));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityExplodeEvent e) {
    if (!e.isCancelled()) {
      List.copyOf(e.blocks()).forEach(this::changed);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    if (!e.isCancelled()) {
      List.copyOf(e.blocks()).forEach(this::changed);
    }
  }

  /** A broken lectern ends its hall and drops its books once; a changed shell block rechecks the room. */
  private void changed(BlockRef block) {
    if (halls.isEmpty()) {
      return;
    }
    InscribedHall ended = halls.get(InscribedHall.key(block));
    if (ended != null) {
      end(ended);
      return;
    }
    Set<String> keys = shellIndex.get(InscribedHall.chunkKey(block.world().uid(), block.x() >> 4, block.z() >> 4));
    if (keys == null) {
      return;
    }
    long packed = InscribedHall.pack(block);
    for (String key : List.copyOf(keys)) {
      InscribedHall hall = halls.get(key);
      if (hall != null && hall.shell.contains(packed)) {
        AdaptApi.scheduler().runAt(hall.lectern.location(), () -> refill(hall), 1L);
      }
    }
  }

  private void end(InscribedHall hall) {
    String key = InscribedHall.key(hall.lectern);
    if (halls.remove(key) == null) {
      return;
    }
    unindex(key);
    save(hall.lectern.world());
    for (Map<Id, Integer> stored : hall.books) {
      ItemRef book = AdaptApi.platform().host().items().create(EnchantingBooks.ENCHANTED_BOOK);
      EnchantingBooks.writeStored(book, stored);
      hall.lectern.world().dropItemNaturally(hall.lectern.center().position(), book);
    }
  }

  /** Floods the hall again from its lectern; the hall works only while it is still closed, owned and within size. */
  private void refill(InscribedHall hall) {
    String key = InscribedHall.key(hall.lectern);
    BlockRef seed = seed(hall.lectern);
    PlayerRef owner = AdaptApi.platform().host().player(hall.owner);
    int level = owner == null ? Math.max(1, hall.level) : Math.max(1, getActiveLevel(owner));
    if (seed == null || !refilling.add(key)) {
      hall.active = seed != null && hall.active;
      return;
    }
    hall.level = level;
    Enclosures.find(owner, seed, rules(level)).thenAccept((Enclosures.Room room) -> {
      refilling.remove(key);
      if (halls.get(key) != hall) {
        return;
      }
      hall.active = room != null && fits(room, level, hall.owner);
      if (room != null) {
        hall.bounds = room.bounds();
        index(hall, room);
      }
      hall.indexed = true;
    });
  }

  private void index(InscribedHall hall, Enclosures.Room room) {
    String key = InscribedHall.key(hall.lectern);
    unindex(key);
    Set<Long> shell = new HashSet<>();
    UUID world = hall.lectern.world().uid();
    for (BlockRef block : room.shell()) {
      shell.add(InscribedHall.pack(block));
      shellIndex.computeIfAbsent(InscribedHall.chunkKey(world, block.x() >> 4, block.z() >> 4), (String ignored) -> ConcurrentHashMap.newKeySet())
          .add(key);
    }
    hall.shell = shell;
    hall.indexed = true;
    hall.active = true;
  }

  private void unindex(String key) {
    shellIndex.values().forEach((Set<String> keys) -> keys.remove(key));
    shellIndex.values().removeIf(Set::isEmpty);
  }

  // Storage: one line per hall in the world's data, written before the book leaves the hand.

  private void load(WorldRef world) {
    if (!loadedWorlds.add(world.uid())) {
      return;
    }
    List<String> lines = store.get(world);
    for (String line : lines == null ? List.<String>of() : lines) {
      InscribedHall hall = InscribedHall.decode(world, line);
      if (hall != null) {
        halls.putIfAbsent(InscribedHall.key(hall.lectern), hall);
      }
    }
  }

  private boolean save(WorldRef world) {
    List<String> lines = new ArrayList<>();
    for (InscribedHall hall : halls.values()) {
      if (hall.lectern.world().uid().equals(world.uid())) {
        lines.add(hall.encode());
      }
    }
    return store.set(world, lines.isEmpty() ? null : lines);
  }

  @ConfigDescription("Bind an enchanted book into a lectern in a room you built and the whole room carries its enchantment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest hall, inside, in blocks across, at levels 1, 2 and 3.", impact = "Higher values enchant bigger rooms.")
    int[] hallWidthByLevel = {24, 32, 48};
    @ConfigDoc(value = "Tallest hall, inside, in blocks, at levels 1, 2 and 3.", impact = "Higher values enchant taller rooms.")
    int[] hallHeightByLevel = {16, 24, 32};
    @ConfigDoc(value = "Books one hall holds at levels 1, 2 and 3.", impact = "Higher values stack more enchantments in a hall.")
    int[] booksPerHallByLevel = {1, 2, 3};
    @ConfigDoc(value = "Halls you may keep at levels 1, 2 and 3.", impact = "Higher values enchant more rooms.")
    int[] hallsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Milliseconds between the hall's effect pulses.", impact = "Lower values react faster to someone entering but cost more.")
    long refreshMillis = 2_000L;
    @ConfigDoc(value = "Ticks each pulse's effects outlast the next pulse.", impact = "Higher values keep effects a little after leaving.")
    int effectSlackTicks = 40;
    @ConfigDoc(value = "Open cells the room check explores per tick.", impact = "Higher values finish the check sooner but cost more per tick.")
    int fillCellsPerTick = 4096;
    @ConfigDoc(value = "Share of the room's closing blocks that must be your own placements.", impact = "Higher values refuse rooms you built less of.")
    double ownedShellShare = 0.5D;
    @ConfigDoc(value = "Share of projectile damage Projectile Protection lets through inside.", impact = "Lower values protect more.")
    double projectileDamageShare = 0.5D;
    @ConfigDoc(value = "Most damage a Thorns wall deals a hostile per pulse.", impact = "Higher values let higher Thorns books hurt more.")
    int thornsDamageCap = 3;
  }
}
