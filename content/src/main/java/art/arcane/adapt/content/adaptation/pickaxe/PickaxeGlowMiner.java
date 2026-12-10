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

package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.Tools;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.player.SkillProgress;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PickaxeGlowMiner extends SimpleAdaptation<PickaxeGlowMiner.Config> {
  public static final Id ID = Id.adapt("pickaxe/glow_miner");
  static final Id GOLDEN_HELMET = Id.minecraft("golden_helmet");
  private static final Id LIGHT = Id.minecraft("light");
  private static final int HARD_MAX_RANGE = 24;
  private static final int HARD_MAX_LIGHTS = 256;
  private static final int HARD_MAX_READS_PER_TICK = 8192;
  private static final Id FORGE_ORES = Id.parse("forge:ores");
  private static final Id COMMON_ORES = Id.parse("c:ores");
  private static final Set<String> DIM = Set.of("coal_ore", "deepslate_coal_ore", "copper_ore", "deepslate_copper_ore",
      "nether_quartz_ore");
  private static final Set<String> MEDIUM = Set.of("iron_ore", "deepslate_iron_ore", "redstone_ore",
      "deepslate_redstone_ore", "lapis_ore", "deepslate_lapis_ore");
  private static final Set<String> BRIGHT = Set.of("gold_ore", "deepslate_gold_ore", "nether_gold_ore");
  private static final Set<String> BRILLIANT = Set.of("diamond_ore", "deepslate_diamond_ore", "emerald_ore",
      "deepslate_emerald_ore", "ancient_debris");

  private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
  private final Map<Id, Integer> tiers = new ConcurrentHashMap<>();
  private final Map<Integer, BlockStateRef> lightStates = new ConcurrentHashMap<>();
  private final Map<UUID, Long> readUntil = playerState();

  public PickaxeGlowMiner() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(GOLDEN_HELMET);
    setInterval(50);
    pulseOwners(() -> 50L, () -> !viewers.isEmpty(),
        (UUID id) -> viewers.containsKey(id) || ownerLevel(id) > 0, this::pulse);
  }

  @Override
  public void addStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, TextFormat.GREEN, "", Format.f(range(0, config)) + "-" + Format.f(range(Integer.MAX_VALUE, config)), 1);
    statLore(v, TextFormat.GREEN, "+", Format.f(config.rangePerSkillLevel, 2), 2);
    v.addLore(TextFormat.GOLD + Text.key("adapt.pickaxe.glow_miner.lore3").resolve());
  }

  /** Ore brightness tiers, dimmest first. */
  enum Tier {
    DIM, MEDIUM, BRIGHT, BRILLIANT;

    int light(Config config) {
      int level = switch (this) {
        case DIM -> config.dimLight;
        case MEDIUM -> config.mediumLight;
        case BRIGHT -> config.brightLight;
        case BRILLIANT -> config.brilliantLight;
      };
      return Math.max(0, Math.min(15, level));
    }
  }

  /** The brightness tier of a vanilla ore, or of a modded block in the loader ore tags; null for anything else. */
  static @Nullable Tier tier(Id type, boolean taggedOre) {
    String path = type.path();
    if (type.isMinecraft()) {
      return DIM.contains(path) ? Tier.DIM : MEDIUM.contains(path) ? Tier.MEDIUM : BRIGHT.contains(path) ? Tier.BRIGHT
          : BRILLIANT.contains(path) ? Tier.BRILLIANT : null;
    }
    if (!taggedOre) {
      return null;
    }
    if (path.contains("diamond") || path.contains("emerald") || path.contains("debris") || path.contains("netherite")) {
      return Tier.BRILLIANT;
    }
    if (path.contains("gold") || path.contains("platinum")) {
      return Tier.BRIGHT;
    }
    if (path.contains("coal") || path.contains("copper") || path.contains("tin") || path.contains("quartz")) {
      return Tier.DIM;
    }
    return Tier.MEDIUM;
  }

  /** Glow range in blocks for a Pickaxes skill level. */
  static int range(int skillLevel, Config config) {
    double reach = config.rangeBase + (Math.max(0, skillLevel) * Math.max(0D, config.rangePerSkillLevel));
    int cap = Math.max(1, Math.min(HARD_MAX_RANGE, config.rangeMax));
    return Math.max(1, Math.min(cap, (int) Math.floor(reach)));
  }

  static boolean wearsGoldenHelmet(PlayerRef player) {
    ItemRef helmet = player.inventory().armor(EquipmentSlot.HEAD);
    return helmet != null && !helmet.isEmpty() && GOLDEN_HELMET.equals(helmet.type());
  }

  private int light(Id type) {
    int ordinal = tiers.computeIfAbsent(type, (Id id) -> {
      boolean tagged = !id.isMinecraft() && (Tools.isBlockTagged(id, FORGE_ORES) || Tools.isBlockTagged(id, COMMON_ORES));
      Tier found = tier(id, tagged);
      return found == null ? -1 : found.ordinal();
    });
    return ordinal < 0 ? 0 : Tier.values()[ordinal].light(getConfig());
  }

  private int skillLevel(PlayerRef player) {
    PlayerProfile profile = getPlayer(player);
    SkillProgress line = profile == null ? null : profile.skill(SkillPickaxes.ID);
    return line == null ? 0 : line.level();
  }

  private boolean active(PlayerRef player) {
    return player.isOnline()
        && (wearsGoldenHelmet(player) || (masterworked(player) && ItemKinds.isPickaxe(player.inventory().mainHand())))
        && isPlayerEnabled(player) && getActiveLevel(player) > 0;
  }

  /** Ore Reader: widens {@code player}'s glow range until {@code until}. */
  void read(PlayerRef player, long until) {
    readUntil.put(player.uuid(), until);
  }

  /** The glow range of {@code player}: the skill's range, times Ore Reader's factor while a scan is fresh. */
  private int reach(PlayerRef player, Config config) {
    int range = range(skillLevel(player), config);
    if (readUntil.getOrDefault(player.uuid(), 0L) <= System.currentTimeMillis()
        || !(getSkill() instanceof SkillPickaxes pickaxes)) {
      return range;
    }
    return Math.max(range, Math.min(HARD_MAX_RANGE, (int) Math.floor(range * pickaxes.oreReaderRangeFactor())));
  }

  void pulse(PlayerRef player) {
    UUID id = player.uuid();
    if (!active(player)) {
      Viewer viewer = viewers.remove(id);
      if (viewer != null) {
        viewer.field().clear(lights(player));
      }
      return;
    }
    Viewer viewer = viewers.computeIfAbsent(id, (UUID ignored) -> new Viewer(player, new GlowMinerField()));
    Loc location = player.location();
    WorldRef world = location.world();
    if (world == null) {
      return;
    }
    Config config = getConfig();
    viewer.field().request(world.uid(), location.blockX(), location.blockY(), location.blockZ(),
        reach(player, config), world.minHeight(), world.maxHeight());
    int budget = Math.max(64, Math.min(HARD_MAX_READS_PER_TICK, config.blockReadsPerTick));
    int maxLights = Math.max(1, Math.min(HARD_MAX_LIGHTS, config.maxLights));
    viewer.field().step(budget, blocks(world), (Id type) -> light(type), lights(player), maxLights);
  }

  private GlowMinerField.Blocks blocks(WorldRef world) {
    return new GlowMinerField.Blocks() {
      private int chunkX = Integer.MIN_VALUE;
      private int chunkZ = Integer.MIN_VALUE;
      private boolean loaded;

      @Override
      public @Nullable BlockStateRef at(int x, int y, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        if (cx != chunkX || cz != chunkZ) {
          chunkX = cx;
          chunkZ = cz;
          loaded = world.isChunkLoaded(cx, cz);
        }
        if (!loaded) {
          return null;
        }
        try {
          return world.blockAt(x, y, z).state();
        } catch (IllegalStateException otherRegion) {
          loaded = false;
          return null;
        }
      }
    };
  }

  private GlowMinerField.Lights lights(PlayerRef player) {
    return new GlowMinerField.Lights() {
      @Override
      public void show(int x, int y, int z, int level, boolean waterlogged) {
        WorldRef world = player.location().world();
        BlockStateRef state = lightState(level, waterlogged);
        if (world != null && state != null) {
          AdaptApi.platform().viewers().sendBlockState(player, new Loc(world, x, y, z), state);
        }
      }

      @Override
      public void restore(int x, int y, int z) {
        WorldRef world = player.location().world();
        if (world == null || !world.isChunkLoaded(x >> 4, z >> 4)) {
          return;
        }
        BlockRef block = world.blockAt(x, y, z);
        AdaptApi.platform().viewers().sendBlockState(player, block.location(), block.state());
      }
    };
  }

  private @Nullable BlockStateRef lightState(int level, boolean waterlogged) {
    int key = waterlogged ? -level - 1 : level;
    BlockStateRef cached = lightStates.get(key);
    if (cached != null) {
      return cached;
    }
    BlockStateRef base = AdaptApi.platform().host().items().blockState(LIGHT);
    if (base == null) {
      return null;
    }
    BlockStateRef state = base.with("level", Integer.toString(level)).with("waterlogged", Boolean.toString(waterlogged));
    lightStates.put(key, state);
    return state;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    touch(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    touch(e.block());
  }

  private void touch(BlockRef block) {
    if (viewers.isEmpty()) {
      return;
    }
    UUID world = block.world().uid();
    for (Viewer viewer : viewers.values()) {
      viewer.field().touch(world, block.x(), block.y(), block.z());
    }
  }

  @Handle(ignoreCancelled = false)
  public void on(PlayerChangedWorldEvent e) {
    Viewer viewer = viewers.remove(e.player().uuid());
    if (viewer != null) {
      viewer.field().forget();
    }
  }

  @Handle(ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    Viewer viewer = viewers.remove(e.player().uuid());
    if (viewer != null) {
      viewer.field().forget();
    }
  }

  @Override
  public void unregister() {
    for (Viewer viewer : viewers.values()) {
      if (viewer.player().isOnline()) {
        viewer.field().clear(lights(viewer.player()));
      }
    }
    viewers.clear();
    super.unregister();
  }

  private record Viewer(PlayerRef player, GlowMinerField field) {
  }

  @ConfigDescription("While you wear a golden helmet, ores near you give off light only you can see.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Glow range in blocks at Pickaxes level 0.", impact = "Higher values light ores farther away from the start.")
    double rangeBase = 4;
    @ConfigDoc(value = "Blocks of range added per Pickaxes skill level.", impact = "Higher values make the range grow faster with the skill.")
    double rangePerSkillLevel = 0.12;
    @ConfigDoc(value = "Largest glow range in blocks; values above 24 count as 24.", impact = "Higher values light farther ores but each scan reads more blocks.")
    int rangeMax = 12;
    @ConfigDoc(value = "Most private light blocks one player sees at once; values above 256 count as 256.", impact = "Higher values light more ore faces but send more block updates.")
    int maxLights = 64;
    @ConfigDoc(value = "Most world blocks read per tick for one player's scan; values above 8192 count as 8192.", impact = "Higher values finish scans sooner but cost more server time per tick.")
    int blockReadsPerTick = 1024;
    @ConfigDoc(value = "Light level of coal, copper and nether quartz ore.", impact = "Higher values make common ores glow brighter.")
    int dimLight = 6;
    @ConfigDoc(value = "Light level of iron, redstone and lapis ore.", impact = "Higher values make mid-tier ores glow brighter.")
    int mediumLight = 9;
    @ConfigDoc(value = "Light level of gold and nether gold ore.", impact = "Higher values make gold ores glow brighter.")
    int brightLight = 12;
    @ConfigDoc(value = "Light level of diamond, emerald and ancient debris.", impact = "Higher values make the rarest ores glow brighter.")
    int brilliantLight = 15;

    public Config() {
      baseCost = 2;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 2;
    }
  }
}
