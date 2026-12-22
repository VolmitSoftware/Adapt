package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Herbalism leading Architect, first ability: Mason's Template copies trees, hedges and flower beds, and a stamp grows
 * the living blocks you do not carry, paid in saplings and bone meal at the rate a bone-meal tree farm gives. Grown
 * leaves are persistent. Each grown block records the whole items it completed, so an undo or the eraser gives back
 * that share and never the block; an unfinished group's items stay spent.
 */
public final class GraftedTemplate extends PairAbility<GraftedTemplate.Config> {
  static final String CUE = "grafted_template";
  static final int PHASE_GROW = 0;
  static final int PHASE_SAPLING = 1;
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");
  private final Map<UUID, Stamp> stamps = playerState();
  private Subscription hook = Subscription.NONE;

  public GraftedTemplate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_sapling"));
    requires(Skyhook.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().flowersPerBoneMealByLevel, level), 1);
    statLore(v, byLevel(getConfig().grownCapByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    hook = Skyhook.templateHook(new Hook());
  }

  @Override
  public void unregister() {
    hook.cancel();
    hook = Subscription.NONE;
    stamps.clear();
    super.unregister();
  }

  /** What growing one block of {@code type} costs, or null when a stamp never grows it. */
  @Nullable Kind kind(Id type) {
    String path = type.path();
    Config config = getConfig();
    if (config.excludedFlowers.contains(path)) {
      return null;
    }
    if (path.endsWith("_leaves")) {
      return Kind.LEAVES;
    }
    if (config.growablePlants.contains(path)) {
      return Kind.PLANT;
    }
    return sapling(path) == null ? null : Kind.LOG;
  }

  /** The sapling a log of this path grows from, or null when it is not a growable log. */
  @Nullable Id sapling(String path) {
    if (path.startsWith("stripped_")) {
      return null;
    }
    for (String suffix : getConfig().logSuffixes) {
      if (path.endsWith(suffix) && path.length() > suffix.length()) {
        String wood = path.substring(0, path.length() - suffix.length());
        for (String override : getConfig().saplingOverrides) {
          int split = override.indexOf('=');
          if (split > 0 && override.substring(0, split).equals(wood)) {
            return Id.minecraft(override.substring(split + 1));
          }
        }
        return Id.minecraft(wood + "_sapling");
      }
    }
    return null;
  }

  /** Grows one stamp cell; null leaves the cell to the player's inventory. */
  @Nullable Skyhook.Supply grow(PlayerRef player, Id type, BlockRef at) {
    int level = getActiveLevel(player);
    Kind kind = kind(type);
    if (level <= 0 || kind == null || !usable() || !requirementsMet(player)
        || !canBlockPlace(player, at.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, at)) {
      return null;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
    if (state == null) {
      return null;
    }
    Stamp stamp = stamp(player);
    if (stamp.grown >= byLevel(getConfig().grownCapByLevel, level)) {
      return null;
    }
    int perBoneMeal = switch (kind) {
      case LOG -> getConfig().logsPerBoneMeal;
      case LEAVES -> getConfig().leavesPerBoneMeal;
      case PLANT -> byLevel(getConfig().flowersPerBoneMealByLevel, level);
    };
    Id sapling = kind == Kind.LOG ? sapling(type.path()) : null;
    Group meal = stamp.groups.computeIfAbsent(kind.name(), (String key) -> new Group());
    Group seed = sapling == null ? null : stamp.groups.computeIfAbsent(sapling.toString(), (String key) -> new Group());
    BuildPayment payment = BuildPayment.player(player);
    ItemRef seedTaken = null;
    if (seed != null && seed.opens(getConfig().logsPerSapling)) {
      seedTaken = payment.take(AdaptApi.platform().host().items().create(sapling, 1));
      if (seedTaken == null) {
        return null;
      }
    }
    ItemRef mealTaken = null;
    if (meal.opens(perBoneMeal)) {
      mealTaken = payment.take(AdaptApi.platform().host().items().create(BONE_MEAL, 1));
      if (mealTaken == null) {
        if (seedTaken != null) {
          BuildPayment.give(player, List.of(seedTaken));
        }
        return null;
      }
    }
    List<ItemRef> paid = new ArrayList<>(2);
    if (seed != null) {
      seed.add(seedTaken, getConfig().logsPerSapling, paid);
    }
    meal.add(mealTaken, perBoneMeal, paid);
    stamp.grown++;
    stamp.saplings += seedTaken == null ? 0 : 1;
    if (seedTaken != null) {
      stamp.sapling = sapling;
    }
    stamp.extend(at);
    if (kind == Kind.LEAVES) {
      state = state.with("persistent", "true");
    }
    return new Skyhook.Supply(state, paid);
  }

  /** The player's stamp in progress: one build asks for its cells within one tick, so a tick later it is over. */
  private Stamp stamp(PlayerRef player) {
    Stamp stamp = stamps.get(player.uuid());
    if (stamp != null) {
      return stamp;
    }
    Stamp fresh = new Stamp();
    stamps.put(player.uuid(), fresh);
    if (!AdaptApi.scheduler().runEntity(player, () -> finish(player, fresh), 1L)) {
      stamps.remove(player.uuid(), fresh);
    }
    return fresh;
  }

  private void finish(PlayerRef player, Stamp stamp) {
    stamps.remove(player.uuid(), stamp);
    if (stamp.grown > 0 && player.isOnline()) {
      fire(player, null, stamp.center(player), false, stamp);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Stamp stamp = context(Stamp.class);
    PlayerRef player = use.player();
    if (stamp == null || stamp.grown <= 0) {
      return Outcome.MISSED;
    }
    addStat(player, "herbalism.grafted-template.grown", stamp.grown);
    addStat(player, "herbalism.grafted-template.saplings", stamp.saplings);
    Loc center = stamp.center(player);
    Vec3 half = stamp.halfSize();
    int blocks = stamp.grown;
    FxArgs grow = FxArgs.builder().integer("phase", PHASE_GROW).integer("blocks", blocks).vector("size", half).build();
    HerbalismFidelity.cue(this, center, CUE, grow, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.HAPPY_VILLAGER, Math.min(getConfig().fallbackPuffs, 4 + blocks / 4), half.x(), half.y(), half.z(), 0D, 0.02D)
            .particle(Particles.COMPOSTER, Math.min(getConfig().fallbackPuffs, 2 + blocks / 8), half.x(), half.y(), half.z(), 0D, 0.01D)
            .chord(Sounds.BLOCK_AZALEA_LEAVES_PLACE, 0.8F, 1.0F, Sounds.BLOCK_GRASS_PLACE, 0.6F, 0.9F));
    if (stamp.saplings > 0 && stamp.sapling != null) {
      Id sapling = stamp.sapling;
      FxArgs pop = FxArgs.builder().integer("phase", PHASE_SAPLING).integer("blocks", stamp.saplings).id("sapling", sapling)
          .vector("size", Vec3.ZERO).build();
      HerbalismFidelity.cue(this, FxAnchors.hand(player, Hand.MAIN_HAND), CUE, pop, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.particle(Particles.itemCrack(AdaptApi.platform().host().items().create(sapling, 1)),
              Math.min(getConfig().fallbackPuffs, 2 + stamp.saplings), 0D, 0.1D, 0D, 0.15D, 0.08D));
    }
    return Outcome.QUIET;
  }

  /** How a grown block is paid: logs in saplings and bone meal, leaves and plants in bone meal. */
  enum Kind {
    LOG, LEAVES, PLANT
  }

  /**
   * One payment group: the first block of every {@code per} takes the item, and the block that completes the group
   * carries it as its paid share. An unfinished group carries nothing, so a refund never exceeds what was used.
   */
  private static final class Group {
    private int count;
    private final List<ItemRef> held = new ArrayList<>(1);

    boolean opens(int per) {
      return count % Math.max(1, per) == 0;
    }

    void add(@Nullable ItemRef taken, int per, List<ItemRef> paid) {
      if (taken != null) {
        held.add(taken);
      }
      count++;
      if (count % Math.max(1, per) == 0) {
        paid.addAll(held);
        held.clear();
      }
    }
  }

  /** What one stamp grew and where, for its cue. */
  private static final class Stamp {
    private final Map<String, Group> groups = new HashMap<>();
    private int grown;
    private int saplings;
    private @Nullable Id sapling;
    private @Nullable BlockRef first;
    private int minX;
    private int minY;
    private int minZ;
    private int maxX;
    private int maxY;
    private int maxZ;

    void extend(BlockRef at) {
      if (first == null) {
        first = at;
        minX = maxX = at.x();
        minY = maxY = at.y();
        minZ = maxZ = at.z();
        return;
      }
      minX = Math.min(minX, at.x());
      minY = Math.min(minY, at.y());
      minZ = Math.min(minZ, at.z());
      maxX = Math.max(maxX, at.x());
      maxY = Math.max(maxY, at.y());
      maxZ = Math.max(maxZ, at.z());
    }

    Loc center(PlayerRef player) {
      if (first == null) {
        return player.location();
      }
      return new Loc(first.world(), (minX + maxX + 1) / 2D, (minY + maxY + 1) / 2D, (minZ + maxZ + 1) / 2D);
    }

    Vec3 halfSize() {
      return new Vec3((maxX - minX + 1) / 2D, (maxY - minY + 1) / 2D, (maxZ - minZ + 1) / 2D);
    }
  }

  private final class Hook implements Skyhook.TemplateHook {
    @Override
    public boolean allow(Id blockType) {
      return kind(blockType) != null || getConfig().copiedOnly.contains(blockType.path());
    }

    @Override
    public Skyhook.@Nullable Supply supply(PlayerRef player, Id blockType, BlockRef at) {
      return grow(player, blockType, at);
    }
  }

  @ConfigDescription("Mason's Template copies living blocks, and a stamp grows the ones you lack from saplings and bone meal.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Logs one sapling pays for.", impact = "Lower values make grown wood cost more saplings.")
    int logsPerSapling = 6;
    @ConfigDoc(value = "Logs one bone meal pays for.", impact = "Lower values make grown wood cost more bone meal.")
    int logsPerBoneMeal = 3;
    @ConfigDoc(value = "Leaves one bone meal pays for.", impact = "Lower values make grown leaves cost more.")
    int leavesPerBoneMeal = 16;
    @ConfigDoc(value = "Small flowers, short grass, ferns and moss one bone meal pays for at levels 1, 2 and 3.", impact = "Higher values make gardens cheaper to stamp.")
    int[] flowersPerBoneMealByLevel = {4, 6, 8};
    @ConfigDoc(value = "Most blocks one stamp grows at levels 1, 2 and 3.", impact = "Higher values grow bigger trees and gardens per stamp.")
    int[] grownCapByLevel = {128, 320, 640};
    @ConfigDoc(value = "Block id endings that count as logs, grown from the sapling of the same wood.", impact = "Adding endings lets more wood blocks grow.")
    List<String> logSuffixes = new ArrayList<>(List.of("_log", "_wood", "_stem", "_hyphae"));
    @ConfigDoc(value = "Woods whose sapling is not named <wood>_sapling, as wood=sapling.", impact = "Lets modded or odd woods grow from the right sapling.")
    List<String> saplingOverrides = new ArrayList<>(List.of("mangrove=mangrove_propagule", "crimson=crimson_fungus",
        "warped=warped_fungus", "pale_oak=pale_oak_sapling"));
    @ConfigDoc(value = "Small flowers, grasses, ferns and moss a stamp grows from bone meal.", impact = "Adding blocks lets more plants grow; removing makes them carried only.")
    List<String> growablePlants = new ArrayList<>(List.of("dandelion", "poppy", "blue_orchid", "allium", "azure_bluet",
        "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley",
        "short_grass", "fern", "moss_block", "moss_carpet"));
    @ConfigDoc(value = "Flowers bone meal cannot make; a stamp never grows them, so they must be carried.", impact = "Add any flower on the server's bone meal blacklist.")
    List<String> excludedFlowers = new ArrayList<>(List.of("wither_rose", "torchflower", "pitcher_plant",
        "open_eyeblossom", "closed_eyeblossom", "torchflower_crop", "pitcher_crop"));
    @ConfigDoc(value = "Living blocks a copy keeps but a stamp never grows: crops planted from your seeds at age 0, vines and mushrooms.", impact = "Adding blocks lets copies keep them.")
    List<String> copiedOnly = new ArrayList<>(List.of("wheat", "carrots", "potatoes", "beetroots", "melon_stem",
        "pumpkin_stem", "nether_wart", "sweet_berry_bush", "vine", "glow_lichen", "brown_mushroom", "red_mushroom"));
    @ConfigDoc(value = "Most growth particles the plain view shows per stamp.", impact = "Higher values show bigger stamps more busily.")
    int fallbackPuffs = 24;
  }
}
