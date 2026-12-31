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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.Form;
import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.State;
import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.Step;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Brewing, first ability: sneak and right-click a brewing stand near your Sorter golem with a finished
 * potion to make it the stand's recipe. The Sorter then brews that potion on the stand from its home chest, one
 * ingredient per cycle, and carries the finished bottles home.
 */
public final class Brewmaster extends PairAbility<Brewmaster.Config> {
  private static final Id STAND = Id.minecraft("brewing_stand");
  private static final State WATER = new State(Form.POTION, "water");
  /** Stand with bottles that do not share one vanilla potion. */
  private static final State MIXED = new State(Form.POTION, "?");
  private static final int HOME_TICKS = 30;
  private static final int STORED_BYTES = 4_096;

  private final MutationStore.ChunkSlot<List<String>> stored;
  private final Map<String, Long> readyAt = new ConcurrentHashMap<>();

  public Brewmaster(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cauldron"));
    setInterval(1000);
    stored = MutationStore.chunk(this, "stands", DataCodecs.STRING_LIST, STORED_BYTES);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().standsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    readyAt.clear();
    super.unregister();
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

  /** Lets every Sorter of the player that is working tend its stands. */
  void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !requirementsMet(player)) {
      return;
    }
    for (GolemHandle golem : Golems.near(player, getConfig().golemRadius, Brewmaster::working)) {
      InventoryRef chest = Golems.homeChest(golem);
      if (chest != null) {
        work(player, golem, chest, level);
      }
    }
  }

  private static boolean working(GolemHandle golem) {
    return golem.state().mode() == GolemMode.WORK && Golems.runs(golem, GolemCoreType.SORTER);
  }

  private void work(PlayerRef player, GolemHandle golem, InventoryRef chest, int level) {
    MobRef body = golem.entity();
    Loc at = body.location();
    double radius = byLevel(getConfig().radiusByLevel, level);
    int limit = byLevel(getConfig().standsByLevel, level);
    long now = System.currentTimeMillis();
    int tended = 0;
    for (Recipe recipe : recipesNear(at, radius)) {
      if (tended >= limit) {
        return;
      }
      BlockRef block = at.world().blockAt(recipe.x(), recipe.y(), recipe.z());
      if (!STAND.equals(block.type())) {
        forget(at.world(), recipe);
        continue;
      }
      if (!recipe.owner().equals(player.uuid()) || !mayWork(player, block.location())) {
        continue;
      }
      tended++;
      String key = key(at.world(), recipe);
      Long ready = readyAt.get(key);
      BrewingStandRef stand = block.brewingStand().orElse(null);
      if (stand == null || (ready != null && now < ready)) {
        continue;
      }
      List<ItemRef> fed = new ArrayList<>();
      List<ItemRef> home = new ArrayList<>();
      if (tend(stand, chest, recipe.target(), fed, home)) {
        readyAt.put(key, now + getConfig().stepDelayMillis);
        BlockOwners.setOwner(block, player.uuid());
        carry(body, block.center(), fed, home);
        show(player, body, block, recipe.target(), !home.isEmpty());
      }
    }
    if (readyAt.size() > 256) {
      readyAt.values().removeIf((Long time) -> time <= now);
    }
  }

  private boolean mayWork(PlayerRef player, Loc stand) {
    return canInteract(player, stand) && canAccessChest(player, stand);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (e.isCancelled() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null
        || !STAND.equals(block.type()) || !player.isSneaking() || getActiveLevel(player) <= 0 || recipeOf(e.item()) == null) {
      return;
    }
    if (sorterNear(player, block.location()) && mayWork(player, block.location()) && fire(player, null, block.location(), false, block)) {
      e.setUseBlock(UseResult.DENY);
    }
  }

  private boolean sorterNear(PlayerRef player, Loc at) {
    return !Golems.near(player.uuid(), at, getConfig().setReach, Brewmaster::working).isEmpty();
  }

  /** The potion in {@code item} as a recipe: a plain vanilla potion vanilla can brew from water. */
  private static @Nullable State recipeOf(@Nullable ItemRef item) {
    State target = BrewRecipes.of(item);
    List<Step> plan = target == null ? null : BrewRecipes.plan(WATER, target);
    return plan == null || plan.isEmpty() ? null : target;
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    State target = recipeOf(use.player().inventory().mainHand());
    if (block == null || target == null) {
      return Outcome.MISSED;
    }
    Recipe recipe = new Recipe(block.pos().x(), block.pos().y(), block.pos().z(), use.player().uuid(), target);
    if (!remember(block.world(), recipe)) {
      return Outcome.MISSED;
    }
    BlockOwners.setOwner(block, use.player().uuid());
    show(use.player(), null, block, target, false);
    return Outcome.QUIET;
  }

  private void show(PlayerRef player, @Nullable MobRef golem, BlockRef stand, State target, boolean finished) {
    Rgb tint = BrewFx.color(Brews.effects(PotionContents.of(Id.minecraft(target.potion()))));
    Loc top = stand.center().add(0D, 0.4D, 0D);
    Vec3 hand = golem == null ? Vec3.ZERO
        : golem.location().position().add(0D, golem.height() * 0.8D, 0D).subtract(stand.center().position());
    cue(top, new FxCue(GolemancyDeclarations.CUE_BREWMASTER, FxArgs.builder().color("tint", tint).vector("hand", hand)
            .flag("finish", finished).flag("set", golem == null).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(finished ? Particles.SPLASH : Particles.WITCH, finished ? 6 : 3, 0D, 0.3D, 0D, 0.2D, 0.05D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, finished ? 1.4F : 1F));
  }

  /** Shows the golem carrying what it fed the stand and walking the first finished potion home, where clients draw layers. */
  private static void carry(MobRef golem, Loc stand, List<ItemRef> fed, List<ItemRef> home) {
    if (!GolemHands.ferry(golem, stand, fed) && home.isEmpty()) {
      return;
    }
    if (!home.isEmpty() && GolemHands.available()) {
      ItemRef potion = home.getFirst();
      AdaptApi.scheduler().runEntity(golem, () -> GolemHands.hold(golem, potion, HOME_TICKS), (long) fed.size() * GolemHands.STEP_TICKS);
    }
  }

  /**
   * One cycle on an idle stand: carries finished bottles home, then refuels, fills empty slots with water at the start of
   * a brew, and puts in the next ingredient. {@code fed} and {@code home} collect what moved; true when anything did.
   */
  private static boolean tend(BrewingStandRef stand, InventoryRef chest, State target, List<ItemRef> fed, List<ItemRef> home) {
    if (stand.brewingTime() > 0) {
      return false;
    }
    boolean moved = false;
    State shared = shared(stand);
    if (target.equals(shared)) {
      moved = collect(stand, chest, target, home);
      shared = shared(stand);
      if (shared != null) {
        return moved;
      }
    }
    if (stand.fuel().isEmpty() && stand.fuelLevel() <= 0 && chest.removeItem(BrewRecipes.BLAZE_POWDER, 1) == 1) {
      stand.setFuel(AdaptApi.platform().host().items().create(BrewRecipes.BLAZE_POWDER));
      fed.add(AdaptApi.platform().host().items().create(BrewRecipes.BLAZE_POWDER));
      moved = true;
    }
    if (shared == null || WATER.equals(shared)) {
      for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
        ItemRef water = stand.bottle(slot).isEmpty() ? takeWater(chest) : null;
        if (water != null) {
          fed.add(water.copy());
          stand.setBottle(slot, water);
          moved = true;
        }
      }
      shared = shared(stand);
    }
    if (stand.ingredient().isEmpty() && shared != null && !MIXED.equals(shared)) {
      List<Step> plan = BrewRecipes.plan(shared, target);
      Id ingredient = plan == null || plan.isEmpty() ? null : plan.getFirst().ingredient();
      if (ingredient != null && chest.removeItem(ingredient, 1) == 1) {
        stand.setIngredient(AdaptApi.platform().host().items().create(ingredient));
        fed.add(AdaptApi.platform().host().items().create(ingredient));
        moved = true;
      }
    }
    return moved;
  }

  /** The vanilla potion every filled bottle slot holds, {@link #MIXED} when they differ or are not vanilla, null when empty. */
  private static @Nullable State shared(BrewingStandRef stand) {
    State shared = null;
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (bottle.isEmpty()) {
        continue;
      }
      State state = BrewRecipes.of(bottle);
      if (state == null || (shared != null && !shared.equals(state))) {
        return MIXED;
      }
      shared = state;
    }
    return shared;
  }

  /** Moves the finished bottles into the chest; what does not fit stays on the stand. */
  private static boolean collect(BrewingStandRef stand, InventoryRef chest, State target, List<ItemRef> home) {
    boolean moved = false;
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (bottle.isEmpty() || !target.equals(BrewRecipes.of(bottle))) {
        continue;
      }
      int left = chest.addItem(bottle.copy()).stream().mapToInt(ItemRef::amount).sum();
      if (left < bottle.amount()) {
        home.add(bottle.copyWithAmount(bottle.amount() - left));
        stand.setBottle(slot, left == 0 ? AdaptApi.platform().host().items().empty() : bottle.copyWithAmount(left));
        moved = true;
      }
    }
    return moved;
  }

  private static @Nullable ItemRef takeWater(InventoryRef chest) {
    List<ItemRef> contents = chest.contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (item != null && !item.isEmpty() && WATER.equals(BrewRecipes.of(item))) {
        ItemRef one = item.copy();
        one.setAmount(1);
        if (item.amount() <= 1) {
          chest.clear(slot);
        } else {
          item.setAmount(item.amount() - 1);
          chest.setItem(slot, item);
        }
        return one;
      }
    }
    return null;
  }

  private static String key(WorldRef world, Recipe recipe) {
    return world.uid() + ":" + recipe.x() + ":" + recipe.y() + ":" + recipe.z();
  }

  /** The recipes of stands within {@code radius} of {@code at}. */
  private List<Recipe> recipesNear(Loc at, double radius) {
    List<Recipe> near = new ArrayList<>();
    WorldRef world = at.world();
    double reach = radius * radius;
    for (int cx = (int) Math.floor(at.x() - radius) >> 4; cx <= (int) Math.floor(at.x() + radius) >> 4; cx++) {
      for (int cz = (int) Math.floor(at.z() - radius) >> 4; cz <= (int) Math.floor(at.z() + radius) >> 4; cz++) {
        List<String> lines = stored.get(world, cx, cz);
        for (String line : lines == null ? List.<String>of() : lines) {
          Recipe recipe = Recipe.parse(line);
          if (recipe != null && recipe.centre(world).distanceSquared(at) <= reach) {
            near.add(recipe);
          }
        }
      }
    }
    return near;
  }

  private boolean remember(WorldRef world, Recipe recipe) {
    List<String> lines = new ArrayList<>(chunkLines(world, recipe));
    lines.removeIf((String line) -> Recipe.parse(line) == null || Recipe.parse(line).samePlace(recipe));
    lines.add(recipe.encode());
    return stored.set(world, recipe.x() >> 4, recipe.z() >> 4, lines);
  }

  private void forget(WorldRef world, Recipe recipe) {
    List<String> lines = new ArrayList<>(chunkLines(world, recipe));
    if (lines.removeIf((String line) -> Recipe.parse(line) == null || Recipe.parse(line).samePlace(recipe))) {
      stored.set(world, recipe.x() >> 4, recipe.z() >> 4, lines.isEmpty() ? null : lines);
    }
  }

  private List<String> chunkLines(WorldRef world, Recipe recipe) {
    List<String> lines = stored.get(world, recipe.x() >> 4, recipe.z() >> 4);
    return lines == null ? List.of() : lines;
  }

  /** The potion a stand brews, for whom, and where the stand is. */
  private record Recipe(int x, int y, int z, UUID owner, State target) {
    String encode() {
      return x + ":" + y + ":" + z + ":" + owner + ":" + target.form().name() + ":" + target.potion();
    }

    static @Nullable Recipe parse(String line) {
      String[] part = line.split(":");
      if (part.length != 6) {
        return null;
      }
      try {
        return new Recipe(Integer.parseInt(part[0]), Integer.parseInt(part[1]), Integer.parseInt(part[2]), UUID.fromString(part[3]),
            new State(Form.valueOf(part[4]), part[5]));
      } catch (IllegalArgumentException e) {
        return null;
      }
    }

    boolean samePlace(Recipe other) {
      return x == other.x && y == other.y && z == other.z;
    }

    Loc centre(WorldRef world) {
      return new Loc(world, x + 0.5D, y + 0.5D, z + 0.5D, 0F, 0F);
    }
  }

  @ConfigDescription("Sneak and right-click a brewing stand near your Sorter golem with a potion: the Sorter brews it from its home chest and carries the results home.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most brewing stands one Sorter tends at levels 1, 2 and 3.", impact = "Higher values run more stands per golem.")
    int[] standsByLevel = {2, 4, 8};
    @ConfigDoc(value = "Blocks from the Sorter within which a stand is tended at levels 1, 2 and 3.", impact = "Higher values reach stands farther from the golem.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Blocks from a working Sorter within which a stand can be given its recipe.", impact = "Higher values let you set stands farther from the golem.")
    double setReach = 6D;
    @ConfigDoc(value = "Blocks from you within which Sorters tend stands.", impact = "Higher values reach farther golems.")
    double golemRadius = 96D;
    @ConfigDoc(value = "Time a stand waits between two steps of the Sorter, in milliseconds.", impact = "Lower values keep stands fed sooner after a cycle ends.")
    long stepDelayMillis = 1_500L;
  }
}
