package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.ShieldReflect;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.blocking.Pavises.Pavise;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Blocking leading Crafting, third ability: a shield, planks and iron make a Field Pavise. Right-clicking the ground
 * plants it as a 3 wide, 2 high wall of real blocks; shots that hit it fly back at their shooter with no player as
 * their owner, while the owner is near and active. Breaking any block or a right-click by its owner takes the whole
 * pavise down and returns the item once with its durability.
 */
public final class FieldPavise extends PairAbility<FieldPavise.Config> {
  public static final Id RECIPE = Id.adapt("blocking-crafting-field-pavise");
  static final Id STAND_IN = Id.minecraft("spruce_planks");
  private static final String NAME_KEY = "adapt.mutated.signature.blocking.crafting.third.item";
  private static final DataKey<Boolean> MARK = DataKey.adapt("blocking_crafting_pavise", DataCodecs.BOOLEAN);
  private final MutationStore.ChunkSlot<List<String>> stored = MutationStore.chunk(this, "pavises", DataCodecs.STRING_LIST, 4096);
  private final MutationStore.PlayerSlot<List<String>> planted = MutationStore.player(this, "planted", DataCodecs.STRING_LIST, 1024);
  private final Pavises pavises = new Pavises();
  private final Map<UUID, Long> moved = new ConcurrentHashMap<>();
  private final Map<UUID, Double> sent = new ConcurrentHashMap<>();

  public FieldPavise(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spruce_trapdoor"));
    Ingredient planks = new Ingredient.Tag(Id.minecraft("planks"));
    Ingredient iron = Ingredient.of(Id.minecraft("iron_ingot"));
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(Ingredient.of(BlockingShields.SHIELD), planks, planks, planks, iron, iron),
        AdaptApi.platform().host().items().create(BlockingShields.SHIELD, 1)));
    registerPairItem("field_pavise", () -> pavise(AdaptApi.platform().host().items().create(BlockingShields.SHIELD, 1)));
  }

  private record Plant(BlockRef base, int fx, int fz, PlayerInteractEvent click) {
  }

  @Override
  public void unregister() {
    pavises.clear();
    moved.clear();
    sent.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, String.valueOf(byLevel(getConfig().maxPlacedByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().reflectShareByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().activeRange, 0), 3);
  }

  static boolean is(@Nullable ItemRef item) {
    return item != null && BlockingShields.isShield(item) && Boolean.TRUE.equals(item.data().get(MARK));
  }

  /** {@code source} remade as a pavise item, keeping its durability. */
  static ItemRef pavise(ItemRef source) {
    ItemRef item = source.copy();
    item.setAmount(1);
    item.data().set(MARK, true);
    item.setDisplayName(TextFormat.WHITE + Text.key(NAME_KEY).resolve());
    return item;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    ItemRef source = null;
    for (ItemRef cell : e.matrix()) {
      source = source == null && cell != null && BlockingShields.isShield(cell) && !is(cell) ? cell : source;
    }
    e.setResult(source != null && getActiveLevel(e.player()) > 0 ? pavise(source) : AdaptApi.platform().host().items().empty());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.changedPosition()) {
      moved.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      pavises.unload(e.world(), e.chunk().x(), e.chunk().z());
    } else {
      scan(e.world(), e.chunk().x(), e.chunk().z());
    }
  }

  private void scan(WorldRef world, int chunkX, int chunkZ) {
    if (pavises.scanned(world.uid(), chunkX, chunkZ) || !world.isChunkLoaded(chunkX, chunkZ)) {
      return;
    }
    pavises.markScanned(world.uid(), chunkX, chunkZ);
    List<String> lines = stored.get(world, chunkX, chunkZ);
    for (String line : lines == null ? List.<String>of() : lines) {
      Pavise pavise = Pavise.decode(world.uid(), line);
      if (pavise != null && pavises.byId(pavise.id) == null) {
        pavises.add(pavise);
      }
    }
  }

  /** The pavise standing in {@code block}, reading the chunks round it the first time; null for anything else. */
  private @Nullable Pavise at(@Nullable BlockRef block) {
    if (block == null || !STAND_IN.equals(block.type())) {
      return null;
    }
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        scan(block.world(), (block.x() >> 4) + dx, (block.z() >> 4) + dz);
      }
    }
    return pavises.at(block);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (clicked == null) {
      return;
    }
    Pavise standing = at(clicked);
    if (standing != null) {
      if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && standing.owner.equals(player.uuid())) {
        e.setCancelled(true);
        takeDown(standing, clicked.world(), player, null);
      } else if (e.action() == InteractAction.LEFT_CLICK_BLOCK && ItemKinds.isAxe(player.inventory().mainHand())
          && canBlockBreak(player, clicked.location())) {
        wear(standing, clicked.world(), getConfig().axeDurabilityPerHit);
      }
      return;
    }
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hand() != null && is(player.inventory().hand(e.hand()))
        && getActiveLevel(player) > 0 && e.clickedFace() != null) {
      e.setCancelled(true);
      Vec3 look = player.location().direction();
      boolean alongX = Math.abs(look.x()) >= Math.abs(look.z());
      int fx = alongX ? (look.x() >= 0D ? 1 : -1) : 0;
      int fz = alongX ? 0 : (look.z() >= 0D ? 1 : -1);
      fire(player, null, clicked.location(), false, new Plant(clicked.relative(e.clickedFace()), fx, fz, e));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Plant plant = context(Plant.class);
    if (plant != null) {
      return plant(use, plant);
    }
    ProjectileHitEvent hit = context(ProjectileHitEvent.class);
    return hit != null && reflect(use.player(), hit, use.level()) ? Outcome.QUIET : Outcome.MISSED;
  }

  private Outcome plant(BlockUse use, Plant plant) {
    PlayerRef player = use.player();
    if (count(player) >= byLevel(getConfig().maxPlacedByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<BlockRef> cells = footprint(plant.base(), plant.fx(), plant.fz());
    for (BlockRef cell : cells) {
      if (!(cell.isAir() || cell.isReplaceable()) || cell.isLiquid() || !canBlockPlace(player, cell.location())
          || !cell.world().entitiesIn(new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D),
          (EntityRef entity) -> entity instanceof LivingRef).isEmpty()) {
        return Outcome.MISSED;
      }
    }
    ItemRef item = player.inventory().hand(plant.click().hand());
    if (!is(item)) {
      return Outcome.MISSED;
    }
    int max = MaxDurability.of(item);
    List<BlockPos> spots = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      cell.setType(STAND_IN, false);
      spots.add(cell.pos());
    }
    player.inventory().setHand(plant.click().hand(), AdaptApi.platform().host().items().empty());
    Pavise pavise = new Pavise(UUID.randomUUID(), player.uuid(), player.world().uid(), spots, Math.max(1, max - item.damage()),
        max, plant.fx(), plant.fz());
    pavises.add(pavise);
    BlockRef anchor = cells.get(0);
    pavises.markScanned(anchor.world().uid(), anchor.x() >> 4, anchor.z() >> 4);
    save(anchor.world(), anchor.x() >> 4, anchor.z() >> 4);
    List<String> mine = new ArrayList<>(planted.getOr(player, List::of));
    mine.add(pavise.id + "@" + anchor.world().uid() + "@" + (anchor.x() >> 4) + "@" + (anchor.z() >> 4));
    planted.set(player, mine);
    addStat(player, "blocking.field-pavise.planted", 1);
    cue(pavise, anchor.world(), false, false, player, (FxEmitter fallback) -> fallback
        .particle(Particles.blockCrack(anchor.state()), 12, 0D, 1D, 0D, 0.6D, 0.05D)
        .chord(Sounds.BLOCK_WOOD_PLACE, 0.9F, 0.9F, Sounds.ITEM_SHIELD_BLOCK, 0.6F, 0.8F));
    return Outcome.QUIET;
  }

  /** Three cells across the facing, two high, middle bottom first. */
  static List<BlockRef> footprint(BlockRef base, int fx, int fz) {
    int sx = -fz;
    int sz = fx;
    List<BlockRef> cells = new ArrayList<>(6);
    for (int dy = 0; dy <= 1; dy++) {
      for (int side : new int[]{0, -1, 1}) {
        cells.add(base.relative(sx * side, dy, sz * side));
      }
    }
    return cells;
  }

  /** Pavises the player has standing, pruning any found gone in a loaded chunk. */
  int count(PlayerRef player) {
    List<String> mine = planted.getOr(player, List::of);
    List<String> kept = new ArrayList<>(mine.size());
    for (String entry : mine) {
      String[] parts = entry.split("@");
      if (parts.length != 4) {
        continue;
      }
      WorldRef world = AdaptApi.platform().host().world(UUID.fromString(parts[1]));
      int chunkX = Integer.parseInt(parts[2]);
      int chunkZ = Integer.parseInt(parts[3]);
      if (world != null && world.isChunkLoaded(chunkX, chunkZ)) {
        scan(world, chunkX, chunkZ);
        if (pavises.byId(UUID.fromString(parts[0])) == null) {
          continue;
        }
      }
      kept.add(entry);
    }
    if (kept.size() != mine.size()) {
      planted.set(player, kept);
    }
    return kept.size();
  }

  private void save(WorldRef world, int chunkX, int chunkZ) {
    List<String> lines = pavises.anchoredIn(world.uid(), chunkX, chunkZ);
    stored.set(world, chunkX, chunkZ, lines.isEmpty() ? null : lines);
  }

  /** Takes the pavise down; a live one goes back to {@code taker} or drops at {@code dropAt}, a worn-out one is lost. */
  private void takeDown(Pavise pavise, WorldRef world, @Nullable PlayerRef taker, @Nullable BlockRef dropAt) {
    if (pavises.byId(pavise.id) == null) {
      return;
    }
    pavises.forget(pavise);
    BlockRef anchor = world.blockAt(pavise.anchor().x(), pavise.anchor().y(), pavise.anchor().z());
    BlockStateRef look = anchor.state();
    for (BlockPos spot : pavise.cells) {
      BlockRef cell = world.blockAt(spot.x(), spot.y(), spot.z());
      if (STAND_IN.equals(cell.type())) {
        cell.setType(Id.minecraft("air"), false);
      }
    }
    save(world, pavise.anchor().x() >> 4, pavise.anchor().z() >> 4);
    PlayerRef owner = AdaptApi.platform().host().player(pavise.owner);
    if (owner != null) {
      List<String> mine = new ArrayList<>(planted.getOr(owner, List::of));
      mine.removeIf((String entry) -> entry.startsWith(pavise.id.toString()));
      planted.set(owner, mine);
    }
    if (pavise.left > 0) {
      ItemRef item = pavise(AdaptApi.platform().host().items().create(BlockingShields.SHIELD, 1));
      if (MaxDurability.perStack()) {
        MaxDurability.set(item, pavise.max);
      }
      item.setDamage(Math.max(0, pavise.max - pavise.left));
      if (taker != null) {
        for (ItemRef spill : taker.inventory().addItem(item)) {
          world.dropItemNaturally(taker.location().position(), spill);
        }
      } else {
        world.dropItemNaturally((dropAt == null ? anchor : dropAt).center().position(), item);
      }
    }
    PlayerRef viewer = taker != null ? taker : owner;
    cue(pavise, world, true, false, viewer, (FxEmitter fallback) -> fallback
        .particle(Particles.blockCrack(look), 10, 0D, 1D, 0D, 0.6D, 0.05D)
        .sound(pavise.left > 0 ? Sounds.BLOCK_WOOD_PLACE : Sounds.ITEM_SHIELD_BLOCK, 0.8F, 0.7F));
  }

  private void wear(Pavise pavise, WorldRef world, int amount) {
    pavise.left -= amount;
    if (pavise.left <= 0) {
      takeDown(pavise, world, null, null);
    } else {
      save(world, pavise.anchor().x() >> 4, pavise.anchor().z() >> 4);
    }
  }

  /** Breaking any cell takes the whole pavise down and drops the item once, never the planks. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    Pavise pavise = at(e.block());
    if (pavise == null || e.isCancelled()) {
      return;
    }
    e.setDropItems(false);
    e.setExperience(0);
    takeDown(pavise, e.block().world(), null, e.block());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef shot = e.projectile();
    Pavise pavise = shot == null ? null : at(e.hitBlock());
    if (pavise == null || BlockingMirror.reflected(shot)) {
      return;
    }
    WorldRef world = e.hitBlock().world();
    PlayerRef owner = AdaptApi.platform().host().player(pavise.owner);
    if (active(owner, e.hitBlock()) && shot.shooter() instanceof LivingRef shooter && shooter.isValid()
        && !shooter.uuid().equals(owner.uuid())) {
      fire(owner, shooter, shot.location(), false, e);
    }
    wear(pavise, world, 1);
  }

  /** The owner is online, in the pavise's world, within range and has moved lately. */
  private boolean active(@Nullable PlayerRef owner, BlockRef cell) {
    if (owner == null || !owner.isOnline() || !owner.world().uid().equals(cell.world().uid())
        || owner.location().position().distanceSquared(cell.center().position())
        > getConfig().activeRange * getConfig().activeRange || getActiveLevel(owner) <= 0) {
      return false;
    }
    Long last = moved.get(owner.uuid());
    return last != null && System.currentTimeMillis() - last <= getConfig().idleMillis;
  }

  /** Fired by a shot into an active pavise: the shot flies back at its shooter with no owner, at a share of its damage. */
  boolean reflect(PlayerRef owner, ProjectileHitEvent e, int level) {
    ProjectileRef shot = e.projectile();
    if (!(shot.shooter() instanceof LivingRef shooter) || !canDamageTarget(owner, shooter)
        || (!(shooter instanceof PlayerRef) && TargetRules.isAlly(owner, shooter))) {
      return false;
    }
    Vec3 back = shooter.location().add(0D, shooter.height() * 0.6D, 0D).position().subtract(shot.location().position());
    if (back.lengthSquared() < 1.0E-4D) {
      return false;
    }
    double speed = Math.max(getConfig().minReflectSpeed, Math.sqrt(shot.velocity().lengthSquared()));
    Vec3 out = e.hitFace() == null ? back.normalize() : new Vec3(e.hitFace().dx(), e.hitFace().dy(), e.hitFace().dz());
    Loc from = shot.location().add(out.multiply(getConfig().reflectClearance));
    ProjectileRef copy = ShieldReflect.launchUnowned(shot, from, back.normalize().multiply(speed));
    if (copy == null) {
      return false;
    }
    e.setCancelled(true);
    sent.put(copy.uuid(), byLevel(getConfig().reflectShareByLevel, level));
    addStat(owner, "blocking.field-pavise.returned", 1);
    GuardFx.cue(this, from, BlockingDeclarations.CUE_FIELD_PAVISE, FxArgs.builder().flag("reflect", true).vector("normal", out).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .burst(Particles.END_ROD, 5, 0.2D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.3F));
    return true;
  }

  /** A returned shot deals its share; a player it hits must be one the owner may hurt. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (sent.isEmpty() || !(e.damager() instanceof ProjectileRef shot)) {
      return;
    }
    Double share = sent.remove(shot.uuid());
    if (share != null) {
      e.setDamage(e.damage() * share);
    }
  }

  private void cue(Pavise pavise, WorldRef world, boolean fold, boolean reflect, @Nullable PlayerRef cause,
                   Consumer<FxEmitter> fallback) {
    BlockPos anchor = pavise.anchor();
    Loc base = new Loc(world, anchor.x() + 0.5D, anchor.y(), anchor.z() + 0.5D);
    GuardFx.cue(this, base, BlockingDeclarations.CUE_FIELD_PAVISE, FxArgs.builder().flag("fold", fold).flag("reflect", reflect)
            .vector("normal", new Vec3(pavise.fx, 0D, pavise.fz)).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, cause, fallback);
  }

  @ConfigDescription("Craft Field Pavises from a shield, planks and iron; planted, they stand as a wall of blocks and send shots back at the shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pavises you may have planted at once at levels 1, 2 and 3.", impact = "Higher values let you build a longer line.")
    int[] maxPlacedByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of a shot's damage it keeps when a pavise sends it back, at levels 1, 2 and 3.", impact = "Higher values punish archers more.")
    double[] reflectShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Farthest the owner may be from a pavise for it to send shots back, in blocks.", impact = "Higher values keep far pavises working.")
    double activeRange = 48D;
    @ConfigDoc(value = "How long since the owner last moved before pavises stop sending shots back, in milliseconds.", impact = "Higher values let idle owners keep reflecting.")
    long idleMillis = 120_000L;
    @ConfigDoc(value = "Pavise durability an axe hit takes.", impact = "Higher values let axes break pavises faster.")
    int axeDurabilityPerHit = 5;
    @ConfigDoc(value = "Least speed a returned shot flies at, in blocks per tick.", impact = "Higher values send slow shots back harder.")
    double minReflectSpeed = 1.2D;
    @ConfigDoc(value = "How far off the face a returned shot starts, in blocks.", impact = "Rarely needs changing.")
    double reflectClearance = 0.3D;
  }
}
