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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.data.Json;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuPaging;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Architect leading Discovery, second ability: walking through a generated structure of a type your level reaches
 * sketches the part around you into a sketchbook, a few sections per structure type. Sneak and swap hands with a
 * Mason's Template to pick a sketch; it loads as the template's copy, stamped and paid by Skyhook as usual. The server
 * structure templates have no port yet, so a sketch is drawn from the generated blocks in the world, never from
 * blocks anyone placed, natural terrain or the blocks a template never copies.
 */
public final class FieldSketches extends PairAbility<FieldSketches.Config> {
  private static final int PAGE_ROWS = 5;
  private final MutationStore.PlayerSlot<List<String>> book;
  private final Map<UUID, Long> scanned = playerState();

  public FieldSketches(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("globe_banner_pattern"));
    book = MutationStore.player(this, "sketchbook", DataCodecs.STRING_LIST, getConfig().sketchbookBytes);
  }

  /** A sketch about to be drawn: the structure it shows and the box of it around the player. */
  private record Drawing(GeneratedStructure structure, Box box, ArchitectPattern pattern, boolean first) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, unlocked(level).size(), 1);
    statLore(v, getConfig().sectionsPerStructure, 2);
    statLore(v, getConfig().sectionSide, 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.changedBlock() || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long last = scanned.get(player.uuid());
    if (last != null && now - last < getConfig().scanMillis) {
      return;
    }
    scanned.put(player.uuid(), now);
    sketchAround(player, e.to());
  }

  /** Sketches the part of a reachable structure around {@code at} when it is new to the sketchbook. */
  void sketchAround(PlayerRef player, Loc at) {
    WorldRef world = at.world();
    if (world == null) {
      return;
    }
    List<String> unlocked = unlocked(getActiveLevel(player));
    List<Sketch> sketches = sketches(player);
    for (GeneratedStructure structure : FirstVisits.structuresAround(at)) {
      String type = structure.structure().toString();
      if (!unlocked.contains(type)) {
        continue;
      }
      List<Sketch> ofType = sketches.stream().filter((Sketch sketch) -> sketch.structure().equals(type)).toList();
      if (ofType.size() >= getConfig().sectionsPerStructure) {
        continue;
      }
      Box box = section(structure.bounds(), at);
      if (box == null || near(ofType, box)) {
        continue;
      }
      ArchitectPattern pattern = ArchitectPattern.copy(world, (int) box.minX(), (int) box.minY(), (int) box.minZ(),
          (int) box.maxX(), (int) box.maxY(), (int) box.maxZ(), this::leftOut, (Id living) -> false);
      if (pattern != null && pattern.count() >= getConfig().minimumBlocks) {
        fire(player, null, at, false, new Drawing(structure, box, pattern, ofType.isEmpty()));
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Drawing drawing = context(Drawing.class);
    if (drawing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<String> stored = new ArrayList<>(book.getOr(player, List::of));
    Box box = drawing.box();
    stored.add(new Sketch(drawing.structure().structure().toString(), (int) box.minX(), (int) box.minY(), (int) box.minZ(),
        SketchCodec.encode(drawing.pattern())).encode());
    if (!book.set(player, stored)) {
      HudStatus.show(player, TextFormat.RED + message("full").resolve(player));
      return Outcome.MISSED;
    }
    WorldRef world = player.world();
    cue(new Loc(world, box.minX(), box.minY(), box.minZ()), new FxCue(ArchitectDeclarations.Cues.FIELD_SKETCHES, FxArgs.builder()
            .text("mode", "sketch").flag("first", drawing.first())
            .vector("size", new Vec3(box.widthX() + 1D, box.height() + 1D, box.widthZ() + 1D)).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.only(player).particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), 8, 0D,
            0D, 0D, 0.5D, 0D).sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.6F, 1.0F));
    HudStatus.show(player, TextFormat.AQUA + message("sketched").withMarkup("structure", label(drawing.structure().structure().toString())).resolve(player));
    addStat(player, "architect.field-sketches.sketched", 1);
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.isSneaking() || !MasonsTemplate.ITEM.is(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || sketches(player).isEmpty()) {
      return;
    }
    e.setCancelled(true);
    open(player, 0);
  }

  private void open(PlayerRef player, int page) {
    List<Sketch> sketches = sketches(player);
    int perPage = PAGE_ROWS * MenuSheet.WIDTH;
    MenuPaging paging = MenuSheet.paging(page, sketches.size(), perPage);
    MenuSheet window = MenuSheet.plain(PAGE_ROWS + 1);
    window.layout(MenuLayout.LIST).theme(Id.adapt("architect"));
    window.title(message("title").resolve(player));
    int first = paging.page() * perPage;
    for (int index = first; index < Math.min(sketches.size(), first + perPage); index++) {
      Sketch sketch = sketches.get(index);
      int shown = index - first;
      int chosen = index;
      window.set((shown % MenuSheet.WIDTH) - (MenuSheet.WIDTH / 2), shown / MenuSheet.WIDTH, MenuEntry.of(Id.minecraft("paper"))
          .name(TextFormat.WHITE + label(sketch.structure()) + " " + (sectionNumber(sketches, index) + 1))
          .lore(TextFormat.GRAY + message("load").resolve(player))
          .role(MenuRole.ACTION)
          .on(ClickKind.LEFT, (MenuClick click) -> {
            MenuSheet.close(click);
            load(player, chosen);
          }));
    }
    window.pager(PAGE_ROWS, paging, player, (MenuClick click, int turned) -> open(player, turned));
    window.closer(PAGE_ROWS, player);
    AdaptApi.platform().menus().open(player, window.build());
  }

  /** Loads sketch {@code index} into the Mason's Template in the main hand as its copy. */
  boolean load(PlayerRef player, int index) {
    List<Sketch> sketches = sketches(player);
    ItemRef held = player.inventory().mainHand();
    Skyhook skyhook = ArchitectBuilds.find(Skyhook.ID, Skyhook.class);
    if (index < 0 || index >= sketches.size() || skyhook == null || !MasonsTemplate.ITEM.is(held) || getActiveLevel(player) <= 0) {
      return false;
    }
    ArchitectPattern pattern = SketchCodec.decode(sketches.get(index).data());
    if (pattern == null || !skyhook.loadCopy(player, held, pattern)) {
      return false;
    }
    BlockRef feet = player.world().blockAt(player.location());
    cue(feet.center(), new FxCue(ArchitectDeclarations.Cues.FIELD_SKETCHES, FxArgs.builder().text("mode", "load")
            .vector("size", new Vec3(pattern.width(), pattern.height(), pattern.depth())).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.only(player).particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F), 6, 0D,
            0.1D, 0D, 0.4D, 0D).sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.5F, 1.2F));
    HudStatus.show(player, TextFormat.AQUA + message("loaded").withMarkup("count", String.valueOf(pattern.count())).resolve(player));
    return true;
  }

  /** The sketches in the player's book, oldest first. */
  List<Sketch> sketches(PlayerRef player) {
    List<Sketch> out = new ArrayList<>();
    for (String line : book.getOr(player, List::of)) {
      Sketch sketch = Sketch.decode(line);
      if (sketch != null) {
        out.add(sketch);
      }
    }
    return out;
  }

  /** The structure types the level reaches: its own tier and every tier below. */
  List<String> unlocked(int level) {
    List<String> out = new ArrayList<>(getConfig().structuresLevel1);
    if (level >= 2) {
      out.addAll(getConfig().structuresLevel2);
    }
    if (level >= 3) {
      out.addAll(getConfig().structuresLevel3);
    }
    return out;
  }

  /** A section of the structure's bounds around the player, standing on the floor under them; null when too thin. */
  private @Nullable Box section(Box bounds, Loc at) {
    int half = getConfig().sectionSide / 2;
    int minX = Math.max((int) Math.floor(bounds.minX()), at.blockX() - half);
    int minZ = Math.max((int) Math.floor(bounds.minZ()), at.blockZ() - half);
    int minY = Math.max((int) Math.floor(bounds.minY()), at.blockY() - 1);
    int maxX = Math.min((int) Math.ceil(bounds.maxX()) - 1, minX + getConfig().sectionSide - 1);
    int maxZ = Math.min((int) Math.ceil(bounds.maxZ()) - 1, minZ + getConfig().sectionSide - 1);
    int maxY = Math.min((int) Math.ceil(bounds.maxY()) - 1, minY + getConfig().sectionSide - 1);
    return maxX < minX || maxY < minY || maxZ < minZ ? null : new Box(minX, minY, minZ, maxX, maxY, maxZ);
  }

  /** Whether a sketch of this type already starts within one section of the box. */
  private boolean near(List<Sketch> ofType, Box box) {
    int side = getConfig().sectionSide;
    for (Sketch sketch : ofType) {
      if (Math.abs(sketch.x() - box.minX()) < side && Math.abs(sketch.y() - box.minY()) < side
          && Math.abs(sketch.z() - box.minZ()) < side) {
        return true;
      }
    }
    return false;
  }

  /** Blocks a sketch leaves out: placed blocks, natural terrain and the excluded list. */
  private boolean leftOut(BlockRef block) {
    String type = block.type().toString();
    return getConfig().terrain.contains(type) || getConfig().excluded.contains(type) || XpProvenance.wasPlaced(block);
  }

  private static int sectionNumber(List<Sketch> sketches, int index) {
    int number = 0;
    for (int earlier = 0; earlier < index; earlier++) {
      number += sketches.get(earlier).structure().equals(sketches.get(index).structure()) ? 1 : 0;
    }
    return number;
  }

  private static String label(String structure) {
    Id id = Id.tryParse(structure);
    String path = id == null ? structure : id.path();
    return path.replace('_', ' ');
  }

  private Text message(String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key);
  }

  /** One sketched section: the structure type, its lower corner in the world, and the packed copy. */
  record Sketch(String structure, int x, int y, int z, String data) {
    private static final String SEPARATOR = "\t";

    String encode() {
      return String.join(SEPARATOR, structure, String.valueOf(x), String.valueOf(y), String.valueOf(z), data);
    }

    static @Nullable Sketch decode(String line) {
      String[] parts = line.split(SEPARATOR, 5);
      if (parts.length != 5) {
        return null;
      }
      try {
        return new Sketch(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), parts[4]);
      } catch (NumberFormatException unreadable) {
        return null;
      }
    }
  }

  /** Packs a copy as gzipped JSON in base64, so mostly empty sections stay small in player data. */
  static final class SketchCodec {
    private SketchCodec() {
    }

    static String encode(ArchitectPattern pattern) {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      try (GZIPOutputStream zip = new GZIPOutputStream(bytes)) {
        zip.write(Json.write(pattern).getBytes(StandardCharsets.UTF_8));
      } catch (IOException impossible) {
        throw new UncheckedIOException(impossible);
      }
      return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    static @Nullable ArchitectPattern decode(String data) {
      try (GZIPInputStream zip = new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)))) {
        ArchitectPattern pattern = Json.read(new String(zip.readAllBytes(), StandardCharsets.UTF_8), ArchitectPattern.class);
        return pattern != null && pattern.isValid() ? pattern : null;
      } catch (IOException | IllegalArgumentException unreadable) {
        return null;
      }
    }
  }

  @ConfigDescription("Structures you walk through are sketched into a book you can load into a Mason's Template.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Structure types sketched from level 1.", impact = "Adding a type lets it be sketched from level 1.")
    List<String> structuresLevel1 = new ArrayList<>(List.of("minecraft:village_plains", "minecraft:village_desert",
        "minecraft:village_savanna", "minecraft:village_snowy", "minecraft:village_taiga", "minecraft:igloo",
        "minecraft:ruined_portal", "minecraft:ruined_portal_desert", "minecraft:ruined_portal_jungle",
        "minecraft:ruined_portal_swamp", "minecraft:ruined_portal_mountain", "minecraft:ruined_portal_ocean",
        "minecraft:ruined_portal_nether", "minecraft:shipwreck", "minecraft:shipwreck_beached", "minecraft:trail_ruins"));
    @ConfigDoc(value = "Structure types added at level 2.", impact = "Adding a type lets it be sketched from level 2.")
    List<String> structuresLevel2 = new ArrayList<>(List.of("minecraft:pillager_outpost", "minecraft:desert_pyramid",
        "minecraft:jungle_pyramid", "minecraft:swamp_hut", "minecraft:ocean_ruin_cold", "minecraft:ocean_ruin_warm",
        "minecraft:monument"));
    @ConfigDoc(value = "Structure types added at level 3.", impact = "Adding a type lets it be sketched from level 3.")
    List<String> structuresLevel3 = new ArrayList<>(List.of("minecraft:bastion_remnant", "minecraft:fortress",
        "minecraft:end_city", "minecraft:ancient_city", "minecraft:mansion", "minecraft:trial_chambers"));
    @ConfigDoc(value = "Sections kept per structure type.", impact = "Higher values keep more of each structure.")
    int sectionsPerStructure = 4;
    @ConfigDoc(value = "Blocks per side of one sketched section.", impact = "Higher values sketch bigger sections that need a larger template to stamp.")
    int sectionSide = 16;
    @ConfigDoc(value = "Fewest blocks a section must hold to be kept.", impact = "Higher values skip sparse sections.")
    int minimumBlocks = 24;
    @ConfigDoc(value = "Milliseconds between looks for structures around a moving player.", impact = "Lower values sketch sooner at more cost.")
    long scanMillis = 1000L;
    @ConfigDoc(value = "Largest stored sketchbook, in bytes.", impact = "Higher values keep more sketches in player data.")
    int sketchbookBytes = 131_072;
    @ConfigDoc(value = "Natural terrain left out of sketches.", impact = "Adding a block keeps it out of sketches.")
    List<String> terrain = new ArrayList<>(List.of("minecraft:grass_block", "minecraft:dirt", "minecraft:coarse_dirt",
        "minecraft:podzol", "minecraft:mycelium", "minecraft:rooted_dirt", "minecraft:mud", "minecraft:stone",
        "minecraft:deepslate", "minecraft:tuff", "minecraft:granite", "minecraft:diorite", "minecraft:andesite",
        "minecraft:calcite", "minecraft:sand", "minecraft:red_sand", "minecraft:gravel", "minecraft:clay",
        "minecraft:snow", "minecraft:snow_block", "minecraft:powder_snow", "minecraft:ice", "minecraft:packed_ice",
        "minecraft:netherrack", "minecraft:soul_sand", "minecraft:soul_soil", "minecraft:end_stone", "minecraft:short_grass",
        "minecraft:grass", "minecraft:tall_grass", "minecraft:fern", "minecraft:large_fern", "minecraft:dead_bush",
        "minecraft:seagrass", "minecraft:tall_seagrass", "minecraft:kelp", "minecraft:kelp_plant", "minecraft:sculk",
        "minecraft:sculk_vein"));
    @ConfigDoc(value = "Blocks never sketched: blocks with no item and blocks a stamp could never pay for.", impact = "Adding a block keeps it out of sketches.")
    List<String> excluded = new ArrayList<>(List.of("minecraft:spawner", "minecraft:trial_spawner", "minecraft:vault",
        "minecraft:reinforced_deepslate", "minecraft:end_portal_frame", "minecraft:budding_amethyst", "minecraft:bedrock",
        "minecraft:structure_void", "minecraft:jigsaw", "minecraft:infested_stone", "minecraft:infested_stone_bricks",
        "minecraft:infested_cracked_stone_bricks", "minecraft:infested_mossy_stone_bricks",
        "minecraft:infested_chiseled_stone_bricks", "minecraft:infested_cobblestone", "minecraft:infested_deepslate"));
  }
}
