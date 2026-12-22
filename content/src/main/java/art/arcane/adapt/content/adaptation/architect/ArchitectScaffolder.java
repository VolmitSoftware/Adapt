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

package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.MaterialNames;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

public class ArchitectScaffolder extends SimpleAdaptation<ArchitectScaffolder.Config> {
  public static final Id ID = Id.adapt("architect/scaffolder");
  public static final PlayerPreference<Control> CONTROL = PlayerPreference.of("control", Control.class, Control.SNEAK, List.of(
          new PlayerPreference.Choice<>(Control.SNEAK, Text.key("adapt.architectscaffolder.preferences.preference_control_sneak"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Control.ARMED, Text.key("adapt.architectscaffolder.preferences.preference_control_armed"), Id.minecraft("scaffolding"), 1))).labelled(Text.key("adapt.architectscaffolder.preferences.preference_control"));
  public static final PlayerPreference<Materials> MATERIALS = PlayerPreference.of("materials", Materials.class, Materials.ALL, List.of(
          new PlayerPreference.Choice<>(Materials.ALL, Text.key("adapt.architectscaffolder.preferences.preference_materials_all"), Id.minecraft("stone"), 1),
          new PlayerPreference.Choice<>(Materials.WOOD, Text.key("adapt.architectscaffolder.preferences.preference_materials_wood"), Id.minecraft("oak_planks"), 1),
          new PlayerPreference.Choice<>(Materials.STONE, Text.key("adapt.architectscaffolder.preferences.preference_materials_stone"), Id.minecraft("stone_bricks"), 1),
          new PlayerPreference.Choice<>(Materials.GLASS, Text.key("adapt.architectscaffolder.preferences.preference_materials_glass"), Id.minecraft("glass"), 1))).labelled(Text.key("adapt.architectscaffolder.preferences.preference_materials"));

  private static final Id AIR = Id.minecraft("air");
  private final Map<ArchitectDemolition.BlockKey, ScaffoldMark> scaffolds = new ConcurrentHashMap<>();
  private final Map<UUID, Set<ArchitectDemolition.BlockKey>> byPlayer = playerState();
  private final Cooldowns denyCd = cooldowns();
  private volatile FilterCache filterCache;

  public ArchitectScaffolder() {
    super(ID);
    registerConfiguration(ArchitectScaffolder.Config.class);
    setIcon(Id.minecraft("scaffolding"));
    setInterval(9220);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("scaffolding"))
        .key("challenge_architect_scaffolder_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("scaffolding"))
            .key("challenge_architect_scaffolder_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_scaffolder_500", "architect.scaffolder.blocks-scaffolded", 500, 300);
    registerMilestone("challenge_architect_scaffolder_5k", "architect.scaffolder.blocks-scaffolded", 5000, 1000);
  }

  private boolean acceptsMaterial(PlayerRef player, Id material) {
    String name = material.path().toUpperCase(Locale.ROOT);
    return switch (preference(player, MATERIALS)) {
      case ALL -> true;
      case WOOD -> name.endsWith("_PLANKS") || name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_STEM") || name.endsWith("_HYPHAE");
      case STONE -> name.contains("STONE") || name.contains("BRICK") || name.contains("DEEPSLATE");
      case GLASS -> name.contains("GLASS");
    };
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CONTROL, MATERIALS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.architect.scaffolder.lore1").resolve());
    statLore(v, TextFormat.GREEN, "", getDurationSeconds(getLevelPercent(level)), 2);
  }


  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef p = e.player();
    forget(e.block());
    if (!buildingArmed(p)) {
      return;
    }

    BlockRef block = e.block();
    Adaptation.BlockActionContext context = resolveBlockPlaceContext(p, block.location(), this::buildingArmed);
    if (context == null) {
      return;
    }

    Id type = block.type();
    if (type.isAir() || !AdaptApi.platform().host().items().isBlock(type)) {
      return;
    }
    ItemRef placedItem = ArchitectDemolition.snapshotPlacedItem(e.itemInHand(), block.state().placementItem());
    if (placedItem == null) {
      return;
    }

    if (!isScaffoldAllowed(type) || !acceptsMaterial(p, type)) {
      playScaffoldDenied(p);
      return;
    }

    UUID id = p.uuid();
    Set<ArchitectDemolition.BlockKey> mine = byPlayer.computeIfAbsent(id, unused -> ConcurrentHashMap.newKeySet());
    if (mine.size() >= getConfig().maxScaffoldsPerPlayer) {
      return;
    }

    if (!payHunger(p)) {
      playScaffoldDenied(p);
      return;
    }

    ArchitectDemolition.BlockKey key = ArchitectDemolition.BlockKey.of(block);
    mine.add(key);
    scaffolds.put(key, new ScaffoldMark(id, type, placedItem, ArchitectDemolition.useCounters(block.state())));
    cue(block.location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.SCAFFOLD_SET), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
        .burst(Particles.CLOUD, 8, 0.25D)
        .burst(Particles.CRIT, 2, 0.15D)
        .sound(Sounds.BLOCK_DEEPSLATE_PLACE, 0.6f, 1.6f));

    addStat(p, "architect.scaffolder.blocks-scaffolded", 1);
    Mutations.landed(this, p);
    int delayTicks = getDurationSeconds(getLevelPercent(context.level())) * 20;
    if (delayTicks > 30) {
      AdaptApi.scheduler().runAt(block.location(), () -> warnScaffold(block), delayTicks - 20);
    }
    AdaptApi.scheduler().runAt(block.location(), () -> expireScaffold(block, 0), delayTicks);
  }

  /** Whether {@code block} holds a live scaffold: one this ability placed that has not dissolved or been broken. */
  public boolean isScaffold(BlockRef block) {
    ScaffoldMark mark = scaffolds.isEmpty() ? null : scaffolds.get(ArchitectDemolition.BlockKey.of(block));
    return mark != null && mark.material().equals(block.type());
  }

  private boolean buildingArmed(PlayerRef player) {
    return (!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SCAFFOLD) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SCAFFOLD) : player.isSneaking()) || preference(player, CONTROL) == Control.ARMED;
  }

  private void warnScaffold(BlockRef block) {
    ScaffoldMark mark = scaffolds.get(ArchitectDemolition.BlockKey.of(block));
    if (mark == null || HighSteel.heldTicks(this, mark.owner(), block, 0) > 0) {
      return;
    }
    cue(block.location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.SCAFFOLD_WARN), FxPriority.AMBIENT,
        FxKind.FUNCTIONAL, null, (FxEmitter fallback) -> fallback
            .burst(Particles.ASH, 3, 0.2D)
            .sound(Sounds.BLOCK_SAND_STEP, 0.3f, 1.4f));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    ScaffoldMark mark = scaffolds.isEmpty() ? null : scaffolds.get(ArchitectDemolition.BlockKey.of(e.block()));
    forget(e.block());
    PlayerRef p = e.player();
    if (mark != null && mark.owner().equals(p.uuid()) && masterworked(p)) {
      dissolveAll(p.uuid());
    }
  }

  /**
   * Masterwork: dissolves every scaffold the player still has, each on its own region and returned as its expiry would
   * return it. The expiry finds its mark gone and does nothing.
   */
  private void dissolveAll(UUID owner) {
    Set<ArchitectDemolition.BlockKey> mine = byPlayer.get(owner);
    if (mine == null) {
      return;
    }
    for (ArchitectDemolition.BlockKey key : List.copyOf(mine)) {
      WorldRef world = AdaptApi.platform().host().world(key.worldId());
      if (world == null) {
        continue;
      }
      BlockRef block = world.blockAt(key.pos().x(), key.pos().y(), key.pos().z());
      AdaptApi.scheduler().runAt(block.location(), () -> removeScaffold(block));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPistonEvent e) {
    forget(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    forget(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    forget(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityChangeBlockEvent e) {
    forget(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    forget(e.block());
  }

  private void forget(List<BlockRef> blocks) {
    for (BlockRef block : blocks) {
      forget(block);
    }
  }

  /** Drops the scaffold mark here, once the block it was set on is broken, moved or replaced. */
  private void forget(BlockRef block) {
    if (scaffolds.isEmpty()) {
      return;
    }

    ArchitectDemolition.BlockKey key = ArchitectDemolition.BlockKey.of(block);
    ScaffoldMark mark = scaffolds.remove(key);
    if (mark == null) {
      return;
    }

    Set<ArchitectDemolition.BlockKey> mine = byPlayer.get(mark.owner());
    if (mine != null) {
      mine.remove(key);
    }
  }

  /**
   * The scaffold's timer: High Steel keeps it while its owner stays near, checking again later, until it has stood
   * {@code heldSoFar} ticks past the timer up to the cap; else it dissolves.
   */
  private void expireScaffold(BlockRef block, int heldSoFar) {
    ScaffoldMark mark = scaffolds.get(ArchitectDemolition.BlockKey.of(block));
    if (mark == null) {
      return;
    }
    int held = HighSteel.heldTicks(this, mark.owner(), block, heldSoFar);
    if (held > 0 && AdaptApi.scheduler().runAt(block.location(), () -> expireScaffold(block, heldSoFar + held), held)) {
      return;
    }
    removeScaffold(block);
  }

  private void removeScaffold(BlockRef block) {
    ArchitectDemolition.BlockKey key = ArchitectDemolition.BlockKey.of(block);
    ScaffoldMark mark = scaffolds.remove(key);
    if (mark == null) {
      return;
    }

    Set<ArchitectDemolition.BlockKey> mine = byPlayer.get(mark.owner());
    if (mine != null) {
      mine.remove(key);
    }

    if (!block.type().equals(mark.material())) {
      return;
    }

    List<ItemRef> refunds = mark.uses().equals(ArchitectDemolition.useCounters(block.state()))
        ? collectRestitution(block, mark.placed()) : List.of();
    clearData(block);
    block.setType(AIR, true);
    PlayerRef owner = AdaptApi.platform().host().player(mark.owner());
    cue(block.location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.SCAFFOLD_DISSOLVE),
        FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .burst(Particles.REVERSE_PORTAL, 6, 0.2D)
            .sound(Sounds.BLOCK_DEEPSLATE_BREAK, 0.6f, 1.4f));

    if (refunds.isEmpty()) {
      return;
    }
    if (owner != null && owner.isOnline()) {
      restitute(owner, block.location(), refunds, () -> {
        cue(owner.location().add(0, 1, 0), FxCue.of(ArchitectDeclarations.Cues.REFUND_GLINT), FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .column(Particles.END_ROD, 4, 1.0D)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.3f, 1.6f));
      });
    } else {
      for (ItemRef refund : refunds) {
        block.world().dropItemNaturally(block.location().position(), refund);
      }
    }
  }

  /** Setting the block to air fires no break event, so nothing else clears custom data such as an elevator's. */
  static void clearData(BlockRef block) {
    if (!block.hasData()) {
      return;
    }
    DataHolder data = block.data();
    for (Id key : List.copyOf(data.keys())) {
      data.remove(key);
    }
  }

  public static void restitute(PlayerRef owner, Loc source, List<ItemRef> refunds, Runnable delivered) {
    AtomicBoolean claimed = new AtomicBoolean();
    Runnable fallback = () -> {
      if (claimed.compareAndSet(false, true)) {
        AdaptApi.scheduler().runAt(source, () -> {
          for (ItemRef refund : refunds) {
            source.world().dropItemNaturally(source.position(), refund);
          }
        });
      }
    };
    Runnable give = () -> {
      if (!owner.isOnline()) {
        fallback.run();
        return;
      }
      if (!claimed.compareAndSet(false, true)) {
        return;
      }
      for (ItemRef refund : refunds) {
        ArchitectFlyIns.toPlayer(refund, source, owner);
        for (ItemRef overflow : owner.inventory().addItem(refund)) {
          owner.world().dropItemNaturally(owner.location().position(), overflow);
        }
      }
      delivered.run();
    };
    if (!AdaptApi.scheduler().runEntity(owner, give, fallback)) {
      fallback.run();
    }
  }

  static List<ItemRef> collectRestitution(BlockRef block, ItemRef placed) {
    if (ArchitectDemolition.keepsContentsInItem(block.type())) {
      ItemRef refund = block.itemWithBlockState(placed);
      return refund == null ? new ArrayList<>(block.drops(null, null)) : List.of(refund);
    }
    InventoryRef inventory = block.blockInventory();
    List<ItemRef> refunds = ArchitectDemolition.restitution(placed.copy(),
        inventory == null ? null : inventory.contents());
    if (inventory != null) {
      ArchitectDemolition.clearInventory(inventory);
    }
    return refunds;
  }

  private int getDurationSeconds(double factor) {
    return (int) Math.max(1, (getConfig().minDurationSeconds + factor * (getConfig().maxDurationSeconds - getConfig().minDurationSeconds)));
  }

  private boolean isScaffoldAllowed(Id type) {
    Config config = getConfig();
    FilterCache cache = filterCache;
    if (cache == null || cache.source() != config.blockFilterMaterials
        || !Objects.equals(cache.mode(), config.blockFilterMode)) {
      cache = new FilterCache(config.blockFilterMaterials, config.blockFilterMode,
          parseFilterMaterials(config.blockFilterMaterials));
      filterCache = cache;
    }

    return isScaffoldAllowed(cache.mode(), cache.materials(), type);
  }

  private boolean payHunger(PlayerRef p) {
    double cost = Math.max(0, getConfig().hungerExhaustionPerScaffold);
    if (cost <= 0) {
      return true;
    }

    if (p.foodLevel() <= 0 && p.saturation() <= 0) {
      return false;
    }

    p.setExhaustion((float) (p.exhaustion() + cost));
    return true;
  }

  private void playScaffoldDenied(PlayerRef p) {
    UUID id = p.uuid();
    if (!denyCd.isReady(id, 1500)) {
      return;
    }

    denyCd.mark(id);
    cue(p.location().add(0, 1, 0), new FxCue(ArchitectDeclarations.Cues.SCAFFOLD_DENIED,
            FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
        (FxEmitter fallback) -> fallback
            .burst(Particles.SMOKE, 3, 0.15D)
            .sound(Sounds.BLOCK_DISPENSER_FAIL, 0.4f, 0.8f));
  }

  static Set<Id> parseFilterMaterials(Collection<String> names) {
    return parseFilterMaterials(names, ArchitectScaffolder::isKnownMaterial);
  }

  /** Material names as the Bukkit code read them ({@code matchMaterial} of the upper-cased name), or a modded id. */
  static Set<Id> parseFilterMaterials(Collection<String> names, Predicate<Id> known) {
    Set<Id> materials = new HashSet<>();
    if (names == null) {
      return materials;
    }

    for (String name : names) {
      if (name == null || name.isBlank()) {
        continue;
      }

      Id material = MaterialNames.match(name.trim().toUpperCase(Locale.ROOT));
      if (material == null || !known.test(material)) {
        material = MaterialNames.modded(name.trim());
      }
      if (material == null) {
        continue;
      }
      if (known.test(material)) {
        materials.add(material);
      }
    }

    return materials;
  }

  private static boolean isKnownMaterial(Id material) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    return registries.exists(RegistryKind.ITEM, material) || registries.exists(RegistryKind.BLOCK, material);
  }

  static boolean isScaffoldAllowed(String mode, Set<Id> materials, Id type) {
    if (mode == null || type == null) {
      return true;
    }

    return switch (mode.trim().toUpperCase(Locale.ROOT)) {
      case "BLACKLIST" -> !materials.contains(type);
      case "WHITELIST" -> materials.contains(type);
      default -> true;
    };
  }

  private record ScaffoldMark(UUID owner, Id material, ItemRef placed, Map<String, String> uses) {
  }

  private record FilterCache(List<String> source, String mode, Set<Id> materials) {
  }

  @ConfigDescription("Sneak-place blocks as temporary scaffolds that dissolve and refund themselves, with an optional material filter and hunger cost.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Scaffold lifetime in seconds at level 0 progression.", impact = "Higher values keep low-level scaffolds in the world longer before dissolving.")
    int minDurationSeconds = 5;
    @ConfigDoc(value = "Scaffold lifetime in seconds at maximum level progression.", impact = "Higher values keep max-level scaffolds in the world longer before dissolving.")
    int maxDurationSeconds = 30;
    @ConfigDoc(value = "Maximum number of active scaffolds tracked per player.", impact = "Higher values let players keep more temporary scaffolds at once.")
    int maxScaffoldsPerPlayer = 24;
    @ConfigDoc(value = "Block filter mode: OFF, BLACKLIST, or WHITELIST.", impact = "BLACKLIST denies the listed materials, WHITELIST allows only the listed materials, OFF applies no filter.")
    String blockFilterMode = "OFF";
    @ConfigDoc(value = "Material names used by the block filter, for example TNT or SAND.", impact = "Entries are denied under BLACKLIST and are the only allowed scaffolds under WHITELIST.")
    List<String> blockFilterMaterials = new ArrayList<>();
    @ConfigDoc(value = "Exhaustion added per scaffolded block, where 4.0 drains half a hunger point. Zero disables the cost.", impact = "Higher values make scaffolding drain hunger faster; zero makes it free.")
    double hungerExhaustionPerScaffold = 0;

    public Config() {
      initialCost = 1;
      baseCost = 2;
      costFactor = 0.5;
    }
  }

  public enum Control { SNEAK, ARMED }

  public enum Materials { ALL, WOOD, STONE, GLASS }
}
