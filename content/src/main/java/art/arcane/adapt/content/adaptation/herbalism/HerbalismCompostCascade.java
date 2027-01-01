/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class HerbalismCompostCascade extends SimpleAdaptation<HerbalismCompostCascade.Config> {

  private static final int CASCADE_TICKS_PER_RING = 2;
  public static final Id ID = Id.adapt("herbalism/compost_cascade");
  public static final PlayerPreference<HerbalismPreferences.Materials> MATERIALS = HerbalismPreferences.materials("materials", Text.key("adapt.herbalism.preferences.herbalismcompostcascade.materials"));
  public static final PlayerPreference<CommonPreferences.Toggle> LEAVES = CommonPreferences.toggle("leaves", Text.key("adapt.herbalism.preferences.herbalismcompostcascade.leaves"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> DROPS = CommonPreferences.toggle("dropped-items", Text.key("adapt.herbalism.preferences.herbalismcompostcascade.dropped-items"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> INVENTORY = CommonPreferences.toggle("inventory-items", Text.key("adapt.herbalism.preferences.herbalismcompostcascade.inventory-items"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> RESERVE = CommonPreferences.toggle("item-reserve", Text.key("adapt.herbalism.preferences.herbalismcompostcascade.item-reserve"), CommonPreferences.Toggle.OFF);

  private static final int MAX_COMPOST_LEVEL = 8;
  private static final int SCAN_BLOCK_BUDGET = 24576;
  private static final int PLAYER_STORAGE_SLOTS = 36;
  private static final int MAX_TRACKED_IMMATURE_CROPS = 512;
  // Skip one held right-click repeat after an empty sweep without starting the item's success cooldown.
  private static final long EMPTY_RETRY_TICKS = 2 * UseDebounce.REPEAT_TICKS;
  private static final DataKey<Byte> REWARD_KEY = DataKey.adapt("compost_cascade_reward", DataCodecs.BYTE);
  private static final Id COMPOSTER = Id.minecraft("composter");
  private static final Id AIR = Id.minecraft("air");
  /**
   * The plant matter a vanilla composter accepts ("grass" is short grass before 1.20.3). Baked food and the produce
   * blocks the cascade never took (hay, melons, pumpkins, wart blocks, shroomlight) are left out, since it empties
   * the inventory into the composter.
   */
  private static final Set<Id> COMPOSTABLE_TYPES = ids(
      "grass", "oak_sapling", "spruce_sapling", "birch_sapling", "jungle_sapling", "acacia_sapling",
      "cherry_sapling", "dark_oak_sapling", "pale_oak_sapling", "mangrove_propagule", "poplar_sapling",
      "mangrove_roots", "oak_leaves", "spruce_leaves", "birch_leaves", "jungle_leaves", "acacia_leaves",
      "cherry_leaves", "dark_oak_leaves", "pale_oak_leaves", "mangrove_leaves", "red_poplar_leaves",
      "orange_poplar_leaves", "yellow_poplar_leaves", "azalea_leaves", "flowering_azalea_leaves", "grass",
      "short_grass", "fern", "bush", "red_shrub", "azalea", "flowering_azalea", "firefly_bush", "dry_short_grass",
      "dry_tall_grass", "seagrass", "sea_pickle", "dandelion", "open_eyeblossom", "closed_eyeblossom", "poppy",
      "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip",
      "oxeye_daisy", "cornflower", "lily_of_the_valley", "wither_rose", "torchflower", "pitcher_plant",
      "spore_blossom", "brown_mushroom", "red_mushroom", "shelf_mushroom", "crimson_fungus", "warped_fungus",
      "crimson_roots", "warped_roots", "nether_sprouts", "weeping_vines", "twisting_vines", "sugar_cane", "kelp",
      "pink_petals", "wildflowers", "leaf_litter", "moss_carpet", "moss_block", "pale_moss_carpet",
      "pale_hanging_moss", "pale_moss_block", "hanging_roots", "big_dripleaf", "small_dripleaf", "cactus",
      "cactus_flower", "brown_mushroom_block", "red_mushroom_block", "mushroom_stem", "vine", "glow_lichen",
      "lily_pad", "sunflower", "lilac", "rose_bush", "peony", "tall_grass", "large_fern", "apple", "wheat_seeds",
      "wheat", "dried_kelp_block", "cocoa_beans", "melon_slice", "dried_kelp", "pumpkin_seeds", "melon_seeds",
      "nether_wart", "carrot", "potato", "torchflower_seeds", "pitcher_pod", "beetroot", "beetroot_seeds",
      "sweet_berries", "glow_berries"
  );
  private static final Set<Id> NON_CROPS = Set.of(Id.minecraft("chorus_plant"), Id.minecraft("sugar_cane"), Id.minecraft("bamboo"));
  private final Map<UUID, Boolean> scanning = playerState();
  private final Map<UUID, EmptyScan> emptyScans = playerState();

  public HerbalismCompostCascade() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("composter"));
    setInterval(600);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("composter"))
        .key("challenge_herbalism_compost_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("bone_meal"))
            .key("challenge_herbalism_compost_25k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_herbalism_compost_1k", "herbalism.compost-cascade.items-composted", 1000, 300);
    registerMilestone("challenge_herbalism_compost_25k", "herbalism.compost-cascade.items-composted", 25000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, MATERIALS, LEAVES, DROPS, INVENTORY, RESERVE);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, getMaxItems(level), 2);
    statLore(v, Format.pc(getFillChance(level), 0), 3);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownTicks(level) * 50D, 1), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if ((action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR) || e.hand() != Hand.MAIN_HAND) {
      return;
    }
    PlayerRef p = e.player();
    if (!p.isSneaking()) {
      return;
    }
    if (action == InteractAction.RIGHT_CLICK_AIR && AdaptApi.scheduler().isRegionized()) {
      return;
    }
    BlockRef composter = BlockClicks.aimed(e, 5);
    if (composter == null || !composter.type().equals(COMPOSTER) || p.hasCooldown(COMPOSTER)) {
      return;
    }

    UUID id = p.uuid();
    EmptyScan last = emptyScans.get(id);
    if (last != null && last.repeated(composter)) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || scanning.putIfAbsent(id, true) != null) {
      return;
    }
    try {
      cascade(p, composter, level, e);
    } finally {
      scanning.remove(id);
    }
  }

  private void cascade(PlayerRef p, BlockRef composter, int level, PlayerInteractEvent e) {
    if (!e.hasBlock() && !ProtectionProbes.attemptBlockUse(p, composter)) {
      return;
    }

    if (!canInteract(p, composter.location()) || !canBlockPlace(p, composter.location())) {
      return;
    }

    int oldLevel = composterLevel(composter.state());
    if (oldLevel < 0) {
      return;
    }

    boolean lent = ownActiveLevel(p) <= 0;
    double fillChance = getFillChance(level);
    int maxItems = getMaxItems(level);
    double radius = getRadius(level) + FieldHand.cascadeReach(this, p);
    Loc center = composter.center();
    WorldRef world = center.world();
    if (world == null) {
      return;
    }

    CompostState state = new CompostState(oldLevel, preference(p, MATERIALS), preferenceEnabled(p, RESERVE) ? 8 : 0);
    CompostBudget budget = splitBudget(maxItems);
    List<BlockRef> immatureCrops = new ArrayList<>();

    state.beginPhase(budget.drops());
    if (preferenceEnabled(p, DROPS)) {
      processDroppedItems(p, world, center, radius, state, fillChance, lent);
    }
    state.beginPhase(budget.growth());
    scanGrowth(p, world, center, radius, level, state, fillChance, immatureCrops);
    state.beginPhase(budget.inventory());
    if (preferenceEnabled(p, INVENTORY)) {
      processInventoryItems(p, center, state, fillChance, lent);
    }

    if (state.consumed <= 0) {
      emptyScans.put(p.uuid(), new EmptyScan(world.uid(), composter.pos(), AdaptApi.platform().host().currentTick()));
      return;
    }
    emptyScans.remove(p.uuid());

    int matured = masterworked(p)
        ? matureCrops(p, center, immatureCrops, immatureCrops.size(), true)
        : matureCrops(p, center, immatureCrops, maturationAttempts(getMaturationAttempts(level), state.totalFills()), false);

    boolean full = Math.max(oldLevel, state.compostLevel) >= MAX_COMPOST_LEVEL;
    int updatedLevel = full ? 0 : Math.max(oldLevel, state.compostLevel);
    composter.setState(composter.state().with("level", Integer.toString(updatedLevel)), true);

    int cooldownTicks = getCooldownTicks(level);
    p.setCooldown(COMPOSTER, cooldownTicks);
    HudStatus.cooldown(p, this, cooldownTicks * 50L);
    e.setCancelled(true);

    addStat(p, "harvest.composted", state.consumed);
    addStat(p, "herbalism.compost-cascade.items-composted", state.consumed);
    if (lent) {
      Mutations.landed(this, p);
    } else {
      xp(p, (state.consumed * getConfig().xpPerItemConsumed)
          + (state.levelGains * getConfig().xpPerLevelGain)
          + (matured * getConfig().xpPerCropMatured));
    }

    double visualRadius = Math.min(8.0D, radius);
    if (Declarations.registered()) {
      HerbalismFidelity.cue(this, center, "cascade_ring", FxArgs.builder().number("radius", visualRadius).build(),
          FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          });
    } else {
      NatureLooks.creepRig(this, center.add(0, -0.5D, 0), visualRadius, 0.6D, 14, NatureLooks.MOSS, FxKind.AESTHETIC, p);
      timeline(center, FxKind.AESTHETIC, p)
          .duration(8)
          .priority(FxPriority.TRANSITION)
          .cullRadius(20)
          .frame((fx, tick, progress) -> {
            if (tick == 0) {
              fx.sound(Sounds.BLOCK_COMPOSTER_FILL, 0.8F, 1.25F);
            } else if (tick == 1) {
              fx.sound(Sounds.BLOCK_COMPOSTER_FILL, 0.5F, 0.9F);
            } else if ((tick & 1) == 0) {
              fx.sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.3F, (float) (1.1D + (progress * 0.6D)));
            }
          })
          .start();
    }

    if (full) {
      HerbalismFidelity.cue(this, center, "compost_ready", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, p,
          (FxEmitter fx) -> {
            NatureLooks.bloomRig(this, center.add(0, 0.5D, 0), 0.6D, 24, new Rgb(120, 230, 120), FxKind.AESTHETIC, p);
            fx.column(Particles.VILLAGER_HAPPY, 6, 1.4D)
                .chord(Sounds.BLOCK_COMPOSTER_READY, 1.0F, 1.12F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.2F);
          });
    }

    dropRewards(p, world, center, level, full, state, lent ? valuableShare(state) : 1D);
  }

  /** {@code forced} counts everything composted here as forced: a lent cascade cannot tell where loose items grew. */
  private void processDroppedItems(PlayerRef p, WorldRef world, Loc center, double radius, CompostState state, double fillChance,
                                   boolean forced) {
    if (state.phaseDone()
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, radius, radius))) {
      return;
    }

    for (EntityRef entity : world.nearbyEntities(center.position(), radius, radius, radius)) {
      if (state.phaseDone()) {
        break;
      }
      if (!(entity instanceof ItemEntityRef item)) {
        continue;
      }

      if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(item))
          || isRewardDrop(item)
          || !canSnatchItem(p, item)) {
        continue;
      }

      ItemRef stack = item.item().copy();
      if (!ItemKinds.isItem(stack) || !isCompostable(stack.type())) {
        continue;
      }

      int transferable = state.transferable(stack);
      if (transferable <= 0) {
        continue;
      }
      int remaining = stack.amount() - transferable;
      if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(item))
          || !ProtectionProbes.attemptItemPickup(p, item, remaining)
          || !item.isValid()
          || item.isDead()) {
        continue;
      }

      ItemRef current = item.item();
      if (!current.isSimilar(stack) || current.amount() != stack.amount()) {
        continue;
      }

      int before = stack.amount();
      if (compostStack(p, stack, state, fillChance, forced) <= 0) {
        continue;
      }
      ExcavationFidelity.flyTo(stack.copyWithAmount(Math.max(1, before - stack.amount())), item.location(), center,
          null);
      if (stack.amount() <= 0) {
        item.remove();
      } else {
        item.setItem(stack);
      }
    }
  }

  private void scanGrowth(PlayerRef p, WorldRef world, Loc center, double radius, int level, CompostState state,
                          double fillChance, List<BlockRef> immatureCrops) {
    boolean consumeLeaves = getConfig().consumeLeaves && preferenceEnabled(p, LEAVES);
    int bursts = getLeafCompostBursts(level);
    double leafFillChance = getLeafFillChance(level, fillChance);
    int[] puffs = {0};

    // Ageability is a property of the block type. Remember irrelevant terrain for this sweep only.
    Set<Id> ignored = new HashSet<>();
    BlockProbe probe = BlockProbe.of(world, (BlockStateRef block) -> isGrowthTarget(block, state, consumeLeaves));
    HerbalismField.sweep(world, center, radius, SCAN_BLOCK_BUDGET, probe,
        () -> state.phaseDone() && immatureCrops.size() >= MAX_TRACKED_IMMATURE_CROPS, (BlockRef b) -> {
      Id type = b.type();
      if (type.isAir() || ignored.contains(type)) {
        return false;
      }
      if (!state.allows(type)) {
        ignored.add(type);
        return false;
      }
      boolean leaf = isLeafBlock(type);
      BlockStateRef ageable = (!leaf || !type.isMinecraft()) && isCropCandidate(type) ? b.state() : null;
      if (ageable != null && ageable.age() >= 0) {
        if (ageable.age() < ageable.maxAge()) {
          if (immatureCrops.size() < MAX_TRACKED_IMMATURE_CROPS && !AdaptApi.settings().isGrowthBlacklisted(type)) {
            immatureCrops.add(b);
          }
          return false;
        }

        if (state.phaseDone()) {
          return false;
        }
        harvestMatureCrop(p, world, b, state, fillChance);
        return true;
      }

      if (consumeLeaves && !state.phaseDone() && leaf) {
        Id expectedLeafType = type;
        if (Mutations.farmed(b) || !canBlockBreak(p, b.location())
            || !ProtectionProbes.attemptBlockBreakProbe(p, b)) {
          return true;
        }
        if (!isCurrentLeaf(p, b, expectedLeafType)) {
          return true;
        }

        ItemRef leaves = AdaptApi.platform().host().items().create(Id.minecraft("oak_leaves"), bursts);
        if (!isCurrentLeaf(p, b, expectedLeafType)
            || compostStack(p, leaves, state, leafFillChance, false) <= 0
            || !isCurrentLeaf(p, b, expectedLeafType)) {
          return true;
        }
        b.setType(AIR, false);

        if (puffs[0] < 8) {
          HerbalismFidelity.cue(this, b.center(), "leaf_compost", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC,
              p, (FxEmitter fx) -> fx
                  .particle(Particles.SPORE_BLOSSOM_AIR, 2, 0, 0.1D, 0, 0.15D, 0.01D)
                  .particle(Particles.COMPOSTER, 1, 0, 0.1D, 0, 0.1D, 0.01D));
          puffs[0]++;
        }
        return true;
      }
      if (type.isMinecraft()) {
        ignored.add(type);
      }
      return false;
    });
  }

  /** Must accept every block {@link #scanGrowth} acts on, since the sweep never reads the others. */
  private boolean isGrowthTarget(BlockStateRef block, CompostState state, boolean consumeLeaves) {
    Id type = block.type();
    if (type.isAir() || !state.allows(type)) {
      return false;
    }
    boolean leaf = isLeafBlock(type);
    return (consumeLeaves && leaf) || ((!leaf || !type.isMinecraft()) && isCropCandidate(type) && block.age() >= 0);
  }

  private void harvestMatureCrop(PlayerRef p, WorldRef world, BlockRef b, CompostState state, double fillChance) {
    Id expectedCropType = b.type();
    if (!canBlockBreak(p, b.location())
        || !canBlockPlace(p, b.location())
        || !ProtectionProbes.attemptBlockBreakProbe(p, b)
        || !ProtectionProbes.attemptBlockPlaceProbe(p, b)) {
      return;
    }
    if (currentCropData(p, b, expectedCropType, true) == null) {
      return;
    }

    List<ItemRef> drops = b.drops(null, null);
    boolean forced = Mutations.farmedHarvest(b);
    int composted = 0;
    for (ItemRef drop : drops) {
      if (!ItemKinds.isItem(drop)) {
        continue;
      }

      if (isCompostable(drop.type())) {
        if (currentCropData(p, b, expectedCropType, true) == null) {
          return;
        }
        composted += compostStack(p, drop, state, fillChance, forced);
      }
    }
    BlockStateRef commitData = currentCropData(p, b, expectedCropType, true);
    if (composted <= 0 || commitData == null) {
      return;
    }
    b.setState(commitData.with("age", "0"), true);

    for (ItemRef drop : drops) {
      if (ItemKinds.isItem(drop) && drop.amount() > 0) {
        world.dropItemNaturally(b.center().position(), drop);
      }
    }
  }

  private void processInventoryItems(PlayerRef p, Loc center, CompostState state, double fillChance, boolean forced) {
    if (state.phaseDone()) {
      return;
    }

    PlayerInventoryRef inventory = p.inventory();
    int slots = Math.min(PLAYER_STORAGE_SLOTS, inventory.size());
    for (int i = 0; i < slots; i++) {
      if (state.phaseDone()) {
        break;
      }

      ItemRef stack = inventory.item(i);
      if (!ItemKinds.isItem(stack) || !isCompostable(stack.type())) {
        continue;
      }

      int before = stack.amount();
      if (compostStack(p, stack, state, fillChance, forced) <= 0) {
        continue;
      }
      ExcavationFidelity.flyTo(stack.copyWithAmount(Math.max(1, before - stack.amount())),
          p.eyeLocation().add(0D, -0.4D, 0D), center, null);
      if (stack.amount() <= 0) {
        inventory.clear(i);
      } else {
        inventory.setItem(i, stack);
      }
    }
  }

  /** Pushes {@code attempts} crops one age step: random picks, or each tracked crop once in order when {@code inOrder}. */
  private int matureCrops(PlayerRef p, Loc center, List<BlockRef> immatureCrops, int attempts, boolean inOrder) {
    if (attempts <= 0 || immatureCrops.isEmpty()) {
      return 0;
    }

    ThreadLocalRandom random = ThreadLocalRandom.current();
    int matured = 0;
    int sparkles = 0;
    for (int i = 0; i < attempts; i++) {
      BlockRef b = immatureCrops.get(inOrder ? i : random.nextInt(immatureCrops.size()));
      Id expectedCropType = b.type();
      if (currentCropData(p, b, expectedCropType, false) == null) {
        continue;
      }

      if (!canBlockPlace(p, b.location())
          || !ProtectionProbes.attemptBlockPlaceProbe(p, b)) {
        continue;
      }

      BlockStateRef commitData = currentCropData(p, b, expectedCropType, false);
      if (commitData == null) {
        continue;
      }
      b.setState(commitData.with("age", Integer.toString(commitData.age() + 1)), true);
      XpProvenance.recordBonemeal(b);
      matured++;

      if (HerbalismFidelity.realGrowth() || sparkles < 6) {
        int ring = (int) Math.floor(Math.hypot(b.x() + 0.5D - center.x(), b.z() + 0.5D - center.z()));
        boolean sparkle = sparkles < 6;
        HerbalismFidelity.cue(this, b.location().add(0.5, 1.0, 0.5), "cascade_wave", FxArgs.builder()
                .integer("delay", ring * CASCADE_TICKS_PER_RING).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
            (FxEmitter fx) -> {
              if (sparkle) {
                fx.particle(Particles.VILLAGER_HAPPY, 2, 0, 0, 0, 0.1D, 0.01D)
                    .particle(Particles.COMPOSTER, 1, 0, 0.1D, 0, 0.1D, 0.01D);
              }
            });
        sparkles++;
      }
    }

    return matured;
  }

  private int compostStack(PlayerRef p, ItemRef stack, CompostState state, double fillChance, boolean forced) {
    int processCount = state.transferable(stack);
    if (processCount <= 0) {
      return 0;
    }

    if (!payItemCost(p, "compost", AdaptApi.platform().host().items().create(stack.type()), processCount, () -> {
      if (stack.amount() < processCount) {
        return false;
      }
      stack.setAmount(stack.amount() - processCount);
      return true;
    })) {
      return 0;
    }

    for (int processed = 0; processed < processCount; processed++) {
      state.processed++;
      state.phaseProcessed++;
      state.consumed++;
      if (forced) {
        state.forcedConsumed++;
      }

      if (ThreadLocalRandom.current().nextDouble() <= fillChance) {
        if (state.compostLevel < MAX_COMPOST_LEVEL) {
          state.compostLevel++;
          state.levelGains++;
        } else {
          state.overflowFills++;
        }
      }
    }
    return processCount;
  }

  static int compostProcessCount(int stackAmount, int phaseLimit, int phaseProcessed) {
    return Math.min(Math.max(0, stackAmount), Math.max(0, phaseLimit - phaseProcessed));
  }

  /** The share of what a lent cascade composted straight from naturally ripened crops and leaves in the field. */
  static double valuableShare(int consumed, int forced) {
    return consumed <= 0 ? 0D : Math.max(0, consumed - forced) / (double) consumed;
  }

  private static double valuableShare(CompostState state) {
    return valuableShare(state.consumed, state.forcedConsumed);
  }

  /** A {@code full} composter is emptied by this cascade and pays the base, ready bonus and valuable rolls once. */
  private void dropRewards(PlayerRef p, WorldRef world, Loc center, int level, boolean full, CompostState state,
                           double valuableShare) {
    int boneMeal = Math.max(0, state.consumed / getItemsPerBoneMeal(level))
        + overflowBoneMeal(state.overflowFills, getOverflowFillsPerBoneMeal());
    if (full) {
      boneMeal += getBaseBoneMeal(level) + getReadyBonusBoneMeal(level);
    }

    if (boneMeal > 0) {
      dropReward(world, center, AdaptApi.platform().host().items().create(Id.minecraft("bone_meal"), Math.min(64, boneMeal)));
    }

    if (!full) {
      return;
    }

    int rolls = getValuableRolls(level);
    int sparkled = 0;
    for (int i = 0; i < rolls; i++) {
      if (valuableShare > 0D && ThreadLocalRandom.current().nextDouble() <= getValuableChance(level) * valuableShare) {
        ItemRef reward = rollValuableReward(level);
        dropReward(world, center, reward);
        if (sparkled < 3) {
          valuableSparkle(p, center, reward.type());
          sparkled++;
        }
      }
    }
  }

  private void dropReward(WorldRef world, Loc center, ItemRef stack) {
    ItemEntityRef dropped = world.dropItem(center.position(), stack);
    dropped.data().set(REWARD_KEY, (byte) 1);
  }

  private boolean isRewardDrop(ItemEntityRef item) {
    return item.data().has(REWARD_KEY);
  }

  private void valuableSparkle(PlayerRef p, Loc center, Id type) {
    HerbalismFidelity.cue(this, center, "valuable", FxArgs.builder().id("gem", type).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, p, (FxEmitter emitter) -> {
          emitter.particle(Particles.WAX_ON, 6, 0, 0.3D, 0, 0.4D, 0.02D)
              .sound(Sounds.BLOCK_AMETHYST_CLUSTER_BREAK, 0.5F, 1.7F);
          if (type.equals(Id.minecraft("diamond"))) {
            emitter.column(Particles.END_ROD, 4, 1.2D).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 2.0F);
          } else if (type.equals(Id.minecraft("emerald"))) {
            emitter.column(Particles.END_ROD, 2, 0.9D);
          }
        });
  }

  private static ItemRef reward(String type, int amount) {
    return AdaptApi.platform().host().items().create(Id.minecraft(type), amount);
  }

  private ItemRef rollValuableReward(int level) {
    double lp = getLevelPercent(level);
    double r = ThreadLocalRandom.current().nextDouble();

    if (r < 0.45) {
      return reward("honeycomb", 1 + ThreadLocalRandom.current().nextInt(1 + Math.max(1, (int) Math.round(lp * 3))));
    }

    if (r < 0.7) {
      return reward("glow_berries", 2 + ThreadLocalRandom.current().nextInt(2 + Math.max(1, (int) Math.round(lp * 4))));
    }

    if (r < 0.88) {
      return reward("amethyst_shard", 1 + ThreadLocalRandom.current().nextInt(1 + Math.max(1, (int) Math.round(lp * 4))));
    }

    if (r < 0.97) {
      return reward("emerald", 1);
    }

    return reward("diamond", 1);
  }

  static CompostBudget splitBudget(int maxItems) {
    int total = Math.max(1, maxItems);
    int growth = (total * 40) / 100;
    int inventory = (total * 20) / 100;
    return new CompostBudget(total - growth - inventory, growth, inventory);
  }

  static int overflowBoneMeal(int overflowFills, int fillsPerBoneMeal) {
    if (fillsPerBoneMeal <= 0) {
      return 0;
    }

    return Math.max(0, overflowFills) / fillsPerBoneMeal;
  }

  static int maturationAttempts(int configuredAttempts, int compostProgress) {
    return Math.max(0, Math.min(configuredAttempts, compostProgress));
  }

  static boolean matchesLeafCommit(Id expectedType, Id currentType) {
    return expectedType != null
        && expectedType.equals(currentType)
        && expectedType.legacyName().endsWith("_LEAVES");
  }

  static boolean matchesCropCommit(Id expectedType, Id currentType, BlockStateRef data,
                                   boolean mature) {
    if (expectedType == null || !expectedType.equals(currentType) || data == null || data.age() < 0) {
      return false;
    }
    return mature
        ? data.age() == data.maxAge()
        : data.age() < data.maxAge();
  }

  private static int composterLevel(BlockStateRef state) {
    String level = state.property("level");
    if (level == null) {
      return -1;
    }
    try {
      return Integer.parseInt(level);
    } catch (NumberFormatException ignored) {
      return -1;
    }
  }

  private boolean isCurrentLeaf(PlayerRef player, BlockRef block, Id expectedType) {
    return ownsCompostTarget(player, block)
        && matchesLeafCommit(expectedType, block.type());
  }

  private BlockStateRef currentCropData(PlayerRef player, BlockRef block, Id expectedType,
                                        boolean mature) {
    if (!ownsCompostTarget(player, block)) {
      return null;
    }
    Id currentType = block.type();
    BlockStateRef currentData = block.state();
    return matchesCropCommit(expectedType, currentType, currentData, mature)
        ? currentData
        : null;
  }

  private boolean ownsCompostTarget(PlayerRef player, BlockRef block) {
    return !AdaptApi.scheduler().isRegionized()
        || (AdaptApi.scheduler().owns(player) && AdaptApi.scheduler().owns(block.location()));
  }

  private boolean isCropCandidate(Id type) {
    return !NON_CROPS.contains(type) && HerbalismGrowables.ageIsRipeness(type);
  }

  private boolean isLeafBlock(Id type) {
    return type.isMinecraft() ? type.path().endsWith("_leaves") : type.legacyName().endsWith("_LEAVES");
  }

  public boolean isCompostable(Id type) {
    return COMPOSTABLE_TYPES.contains(type);
  }

  private static Set<Id> ids(String... paths) {
    Set<Id> out = new HashSet<>();
    for (String path : paths) {
      out.add(Id.minecraft(path));
    }
    return Set.copyOf(out);
  }

  private int getMaxItems(int level) {
    return Math.max(1, (int) Math.round(getConfig().maxItemsBase + (getLevelPercent(level) * getConfig().maxItemsFactor)));
  }

  public double getRadius(int level) {
    return Math.max(1, getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor));
  }

  private double getFillChance(int level) {
    return Math.min(getConfig().maxFillChance, getConfig().fillChanceBase + (getLevelPercent(level) * getConfig().fillChanceFactor));
  }

  private double getLeafFillChance(int level, double baseFillChance) {
    return Math.min(1.0, baseFillChance * (getConfig().leafFillChanceMultiplierBase + (getLevelPercent(level) * getConfig().leafFillChanceMultiplierFactor)));
  }

  private int getLeafCompostBursts(int level) {
    return Math.max(1, (int) Math.round(getConfig().leafCompostBurstsBase + (getLevelPercent(level) * getConfig().leafCompostBurstsFactor)));
  }

  private int getCooldownTicks(int level) {
    return Math.max(4, (int) Math.round(getConfig().cooldownTicksBase - (getLevelPercent(level) * getConfig().cooldownTicksReduction)));
  }

  private int getBaseBoneMeal(int level) {
    return Math.max(0, (int) Math.round(getConfig().boneMealBase + (getLevelPercent(level) * getConfig().boneMealFactor)));
  }

  private int getReadyBonusBoneMeal(int level) {
    return Math.max(0, (int) Math.round(getConfig().readyBonusBoneMealBase + (getLevelPercent(level) * getConfig().readyBonusBoneMealFactor)));
  }

  private int getItemsPerBoneMeal(int level) {
    return Math.max(1, (int) Math.round(getConfig().itemsPerBoneMealBase - (getLevelPercent(level) * getConfig().itemsPerBoneMealReduction)));
  }

  private int getOverflowFillsPerBoneMeal() {
    return Math.max(1, (int) Math.round(getConfig().overflowFillsPerBoneMeal));
  }

  private int getMaturationAttempts(int level) {
    return Math.max(0, (int) Math.round(getConfig().maturationAttemptsBase
        + (Math.max(0, level - 1) * getConfig().maturationAttemptsPerLevel)));
  }

  private double getValuableChance(int level) {
    return Math.min(getConfig().maxValuableChance, getConfig().valuableChanceBase + (getLevelPercent(level) * getConfig().valuableChanceFactor));
  }

  private int getValuableRolls(int level) {
    return Math.max(0, (int) Math.round(getConfig().valuableRollsBase + (getLevelPercent(level) * getConfig().valuableRollsFactor)));
  }

  @ConfigDescription("Sneak-right-click a composter to consume nearby drops, harvest and replant mature crops, compost your inventory, and spend the compost maturing nearby crops.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Allows the cascade to break and compost nearby leaf blocks.", impact = "True lets the cascade strip leaves inside its radius; false leaves trees untouched.")
    boolean consumeLeaves = false;
    @ConfigDoc(value = "Controls Radius Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusBase = 5.0;
    @ConfigDoc(value = "Controls Radius Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusFactor = 12.0;
    @ConfigDoc(value = "Controls Max Items Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxItemsBase = 80.0;
    @ConfigDoc(value = "Controls Max Items Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxItemsFactor = 240.0;
    @ConfigDoc(value = "Controls Fill Chance Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fillChanceBase = 0.5;
    @ConfigDoc(value = "Controls Fill Chance Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fillChanceFactor = 0.42;
    @ConfigDoc(value = "Controls Max Fill Chance for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxFillChance = 0.98;
    @ConfigDoc(value = "Controls Leaf Compost Bursts Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double leafCompostBurstsBase = 3;
    @ConfigDoc(value = "Controls Leaf Compost Bursts Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double leafCompostBurstsFactor = 9;
    @ConfigDoc(value = "Controls Leaf Fill Chance Multiplier Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double leafFillChanceMultiplierBase = 1.35;
    @ConfigDoc(value = "Controls Leaf Fill Chance Multiplier Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double leafFillChanceMultiplierFactor = 0.7;
    @ConfigDoc(value = "Controls Cooldown Ticks Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksBase = 36.0;
    @ConfigDoc(value = "Controls Cooldown Ticks Reduction for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksReduction = 28.0;
    @ConfigDoc(value = "Controls Bone Meal Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double boneMealBase = 2.0;
    @ConfigDoc(value = "Controls Bone Meal Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double boneMealFactor = 6.0;
    @ConfigDoc(value = "Controls Ready Bonus Bone Meal Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double readyBonusBoneMealBase = 2.0;
    @ConfigDoc(value = "Controls Ready Bonus Bone Meal Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double readyBonusBoneMealFactor = 8.0;
    @ConfigDoc(value = "Controls Items Per Bone Meal Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double itemsPerBoneMealBase = 20.0;
    @ConfigDoc(value = "Controls Items Per Bone Meal Reduction for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double itemsPerBoneMealReduction = 14.0;
    @ConfigDoc(value = "Compost fills wasted on a full composter that are worth one extra bone meal.", impact = "Lower values convert overflow compost into bone meal faster; higher values waste more of it.")
    double overflowFillsPerBoneMeal = 4;
    @ConfigDoc(value = "Crop maturation attempts granted at level one.", impact = "Higher values let a single cascade push more nearby crops one growth stage forward.")
    double maturationAttemptsBase = 6;
    @ConfigDoc(value = "Additional crop maturation attempts granted per adaptation level above one.", impact = "Higher values make each level mature noticeably more crops per cascade.")
    double maturationAttemptsPerLevel = 6;
    @ConfigDoc(value = "Controls Valuable Chance Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double valuableChanceBase = 0.01;
    @ConfigDoc(value = "Controls Valuable Chance Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double valuableChanceFactor = 0.09;
    @ConfigDoc(value = "Controls Max Valuable Chance for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxValuableChance = 0.12;
    @ConfigDoc(value = "Controls Valuable Rolls Base for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double valuableRollsBase = 1;
    @ConfigDoc(value = "Controls Valuable Rolls Factor for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double valuableRollsFactor = 3;
    @ConfigDoc(value = "Controls Xp Per Item Consumed for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerItemConsumed = 1.2;
    @ConfigDoc(value = "Controls Xp Per Level Gain for the Herbalism Compost Cascade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerLevelGain = 2.8;
    @ConfigDoc(value = "Experience granted for every nearby crop the cascade matures.", impact = "Higher values reward the maturation phase more heavily.")
    double xpPerCropMatured = 2.0;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 6;
      initialCost = 2;
    }
  }

  record CompostBudget(int drops, int growth, int inventory) {
  }

  /** Empty attempts leave vanilla interaction and the player's item cooldown untouched. */
  private record EmptyScan(UUID world, BlockPos pos, long tick) {
    boolean repeated(BlockRef target) {
      long elapsed = AdaptApi.platform().host().currentTick() - tick;
      return elapsed >= 0 && elapsed < EMPTY_RETRY_TICKS && pos.equals(target.pos()) && world.equals(target.world().uid());
    }
  }

  private static class CompostState {
    private final HerbalismPreferences.Materials materials;
    private final int reserve;
    private int compostLevel;
    private int processed;
    private int consumed;
    private int levelGains;
    private int overflowFills;
    private int forcedConsumed;
    private int phaseProcessed;
    private int phaseLimit;

    private CompostState(int compostLevel, HerbalismPreferences.Materials materials, int reserve) {
      this.compostLevel = compostLevel;
      this.materials = materials;
      this.reserve = reserve;
    }

    private boolean allows(Id type) {
      return materials == HerbalismPreferences.Materials.ALL || materials.allows(type);
    }

    private int transferable(ItemRef stack) {
      return allows(stack.type()) ? compostProcessCount(stack.amount() - reserve, phaseLimit, phaseProcessed) : 0;
    }

    private void beginPhase(int limit) {
      phaseProcessed = 0;
      phaseLimit = Math.max(0, limit);
    }

    private boolean phaseDone() {
      return phaseProcessed >= phaseLimit;
    }

    private int totalFills() {
      return levelGains + overflowFills;
    }
  }
}
