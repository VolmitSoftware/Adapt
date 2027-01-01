package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.discovery.upgraded.AtlasGui;
import art.arcane.adapt.content.data.Json;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Discovery leading Architect, first ability: a right click with the Mason's Template while standing inside a generated
 * structure copies the structure piece around you into the template; from level 2 the copy is also kept as a plan in
 * the Explorer's Atlas and can be loaded onto any template later. The stamp is Skyhook's own.
 */
public final class BorrowedPlans extends PairAbility<BorrowedPlans.Config> {
  static final Id CUE = Id.adapt("discovery/borrowed_plans");
  static final char SEPARATOR = '\u0001';
  private static final Id CARTOGRAPHY = Id.minecraft("ui.cartography_table.take_result");
  private static final int BUFFER = 4096;

  private final MutationStore.PlayerSlot<List<String>> plans;
  /** Dispatch id of the click that may copy; on Bukkit each priority gets its own event object for one click. */
  private final Map<UUID, Long> armed = playerState();
  private final Subscription atlas;

  public BorrowedPlans(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("structure_void"));
    requires(Skyhook.ID);
    plans = MutationStore.player(this, "plans", DataCodecs.STRING_LIST, planSlotCap());
    atlas = AtlasGui.addPage(new PlansPage());
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int side = side(level);
    statLore(v, side + " x " + side + " x " + side, 1);
    statLore(v, planSlots(level), 2);
    statLore(v, TextFormat.GREEN, "", "", 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Before the template runs: a right click with an empty template, or into the air, may copy the piece instead. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  @ReceiveCancelledEvents
  public void arm(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || e.hand() != Hand.MAIN_HAND || !e.startsItemUse() || player.isSneaking()
        || getActiveLevel(player) <= 0) {
      return;
    }
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data data = tool == null ? null : tool.read(e.item()).orElse(null);
    if (data == null) {
      return;
    }
    if (e.clickedBlock() == null || (!data.hasPattern() && data.corner == null)) {
      armed.put(player.uuid(), e.dispatchId());
    }
  }

  /** After the template ran: the armed click copies the piece around the player, replacing a corner it just set. */
  @Handle(priority = EventPriority.MONITOR)
  @ReceiveCancelledEvents
  public void capture(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (armed.remove(player.uuid(), e.dispatchId())) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Skyhook skyhook = PairAbility.owned(Skyhook.ID, Skyhook.class);
    Loc at = player.location();
    Box piece = FirstVisits.pieceAround(at);
    if (skyhook == null || context(PlayerInteractEvent.class) == null || piece == null) {
      return Outcome.MISSED;
    }
    int side = side(use.level());
    Box copied = clip(piece, at, side);
    ItemRef held = player.inventory().mainHand();
    if (!skyhook.captureBox(player, held, copied, side)) {
      return Outcome.MISSED;
    }
    HudStatus.show(player, TextFormat.AQUA + message("copied").resolve(player));
    if (planSlots(use.level()) > 0) {
      keep(player, use.level(), planName(at, piece, copied));
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    outline(player, copied);
    return Outcome.QUIET;
  }

  /** Saves the template's fresh copy as a plan when a slot is free and it fits the size cap. */
  private void keep(PlayerRef player, int level, String name) {
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data data = tool == null ? null : tool.read(player.inventory().mainHand()).orElse(null);
    if (data == null || !data.hasPattern()) {
      return;
    }
    List<String> kept = new ArrayList<>(plans.getOr(player, List::of));
    if (kept.size() >= planSlots(level)) {
      HudStatus.show(player, TextFormat.RED + message("plans_full").resolve(player));
      return;
    }
    String encoded = encode(data.pattern);
    if (encoded.length() > getConfig().planBytes) {
      HudStatus.show(player, TextFormat.RED + message("plan_too_large").resolve(player));
      return;
    }
    kept.add(name + SEPARATOR + encoded);
    if (plans.set(player, kept)) {
      HudStatus.show(player, TextFormat.AQUA + message("plan_saved").withMarkup("name", name).resolve(player));
    }
  }

  /**
   * The chalk outline of the copied box, for its owner alone: four cues at alternate corners, each drawing the three
   * edges that leave its corner, so the four together trace all twelve. Bystanders hear the page turn.
   */
  private void outline(PlayerRef player, Box box) {
    WorldRef world = player.world();
    double[] xs = {box.minX(), box.maxX()};
    double[] ys = {box.minY(), box.maxY()};
    double[] zs = {box.minZ(), box.maxZ()};
    int[][] corners = {{0, 0, 0}, {1, 1, 0}, {1, 0, 1}, {0, 1, 1}};
    for (int index = 0; index < corners.length; index++) {
      int[] c = corners[index];
      Vec3 corner = new Vec3(xs[c[0]], ys[c[1]], zs[c[2]]);
      Vec3 alongX = new Vec3(xs[1 - c[0]], corner.y(), corner.z());
      Vec3 alongY = new Vec3(corner.x(), ys[1 - c[1]], corner.z());
      Vec3 alongZ = new Vec3(corner.x(), corner.y(), zs[1 - c[2]]);
      boolean lead = index == 0;
      FxArgs args = FxArgs.builder().entity("viewer", player.uuid()).vector("x", alongX).vector("y", alongY)
          .vector("z", alongZ).integer("ticks", getConfig().outlineTicks).flag("lead", lead).build();
      cue(new Loc(world, corner.x(), corner.y(), corner.z()), new FxCue(CUE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
          player, (FxEmitter fx) -> {
            FxEmitter own = fx.only(player);
            for (Vec3 to : List.of(alongX, alongY, alongZ)) {
              own.line(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), to.x(), to.y(), to.z(),
                  Math.max(2, (int) Math.ceil(to.distance(corner))));
            }
            if (lead) {
              own.sound(CARTOGRAPHY, 0.5F, 1.0F);
            }
          });
    }
    sfx(player.location(), Sounds.ITEM_BOOK_PAGE_TURN, 0.6F, 1.0F, FxKind.AESTHETIC, player);
  }

  /** {@code piece} cut down to at most {@code side} blocks a side, centred on the player where the piece is larger. */
  static Box clip(Box piece, Loc at, int side) {
    int[] x = axis((int) Math.floor(piece.minX()), (int) Math.ceil(piece.maxX()), at.blockX(), side);
    int[] y = axis((int) Math.floor(piece.minY()), (int) Math.ceil(piece.maxY()), at.blockY(), side);
    int[] z = axis((int) Math.floor(piece.minZ()), (int) Math.ceil(piece.maxZ()), at.blockZ(), side);
    return new Box(x[0], y[0], z[0], x[1], y[1], z[1]);
  }

  private static int[] axis(int min, int max, int at, int side) {
    if (max - min <= side) {
      return new int[]{min, max};
    }
    int start = Math.max(min, Math.min(at - (side / 2), max - side));
    return new int[]{start, start + side};
  }

  private String planName(Loc at, Box piece, Box copied) {
    String structure = "";
    for (GeneratedStructure found : FirstVisits.structuresAround(at)) {
      if (found.bounds().equals(piece)) {
        structure = DiscoverySixthSense.structureName(found.structure(), found.type());
        break;
      }
    }
    String size = (int) copied.widthX() + "x" + (int) copied.height() + "x" + (int) copied.widthZ();
    return structure.isEmpty() ? size : structure + " " + size;
  }

  /** The pattern as JSON, deflated and Base64 encoded. */
  static String encode(ArchitectPattern pattern) {
    byte[] json = Json.write(pattern).getBytes(StandardCharsets.UTF_8);
    Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
    deflater.setInput(json);
    deflater.finish();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[BUFFER];
    while (!deflater.finished()) {
      int written = deflater.deflate(buffer);
      out.write(buffer, 0, written);
    }
    deflater.end();
    return Base64.getEncoder().encodeToString(out.toByteArray());
  }

  static @Nullable ArchitectPattern decode(String text) {
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(Base64.getDecoder().decode(text));
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buffer = new byte[BUFFER];
      while (!inflater.finished()) {
        int read = inflater.inflate(buffer);
        if (read == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
          return null;
        }
        out.write(buffer, 0, read);
      }
      ArchitectPattern pattern = Json.read(out.toString(StandardCharsets.UTF_8), ArchitectPattern.class);
      return pattern == null || !pattern.isValid() ? null : pattern;
    } catch (IllegalArgumentException | DataFormatException unreadable) {
      return null;
    } finally {
      inflater.end();
    }
  }

  /** The player's saved plans, oldest first, as name and encoded pattern. */
  List<String[]> plans(PlayerRef player) {
    List<String[]> read = new ArrayList<>();
    for (String line : plans.getOr(player, List::of)) {
      int split = line.indexOf(SEPARATOR);
      if (split > 0) {
        read.add(new String[]{line.substring(0, split), line.substring(split + 1)});
      }
    }
    return read;
  }

  /** Writes plan {@code index} onto the template in the main hand. */
  boolean load(PlayerRef player, int index) {
    List<String[]> saved = plans(player);
    Skyhook skyhook = PairAbility.owned(Skyhook.ID, Skyhook.class);
    MasonsTemplate tool = MasonsTemplate.find();
    ItemRef held = player.inventory().mainHand();
    if (index < 0 || index >= saved.size() || skyhook == null || tool == null || !tool.is(held)) {
      HudStatus.show(player, TextFormat.RED + message("hold_template").resolve(player));
      return false;
    }
    ArchitectPattern pattern = decode(saved.get(index)[1]);
    if (pattern == null || !skyhook.loadCopy(player, held, pattern)) {
      return false;
    }
    HudStatus.show(player, TextFormat.AQUA + message("plan_loaded").withMarkup("name", saved.get(index)[0]).resolve(player));
    return true;
  }

  void forget(PlayerRef player, int index) {
    List<String> kept = new ArrayList<>(plans.getOr(player, List::of));
    if (index >= 0 && index < kept.size()) {
      kept.remove(index);
      plans.set(player, kept.isEmpty() ? null : kept);
    }
  }

  private Text message(String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key);
  }

  int side(int level) {
    return Math.max(1, byLevel(getConfig().captureSideByLevel, level));
  }

  int planSlots(int level) {
    return Math.max(0, byLevel(getConfig().planSlotsByLevel, level));
  }

  private int planSlotCap() {
    int most = 0;
    for (int slots : getConfig().planSlotsByLevel) {
      most = Math.max(most, slots);
    }
    return Math.max(1, most) * (getConfig().planBytes + getConfig().planBytesOverhead);
  }

  @Override
  public void unregister() {
    atlas.cancel();
    super.unregister();
  }

  /** The Plans page of the Explorer's Atlas: a left click loads a plan onto the held template, a right click drops it. */
  private final class PlansPage implements AtlasGui.AtlasPage {
    @Override
    public Id icon() {
      return Id.minecraft("structure_void");
    }

    @Override
    public @Nullable Text label(PlayerRef player) {
      return planSlots(getActiveLevel(player)) > 0 ? message("plans") : null;
    }

    @Override
    public void open(PlayerRef player, Runnable back) {
      List<String[]> saved = plans(player);
      MenuSheet window = MenuSheet.plain(2);
      window.layout(MenuLayout.LIST).theme(Id.adapt("discovery"));
      window.title(message("plans").resolve(player));
      for (int index = 0; index < saved.size() && index < MenuSheet.WIDTH; index++) {
        int chosen = index;
        window.set(MenuSheet.centeredPosition(index, Math.min(saved.size(), MenuSheet.WIDTH)), 0,
            MenuEntry.of(Id.minecraft("paper"))
                .name(TextFormat.WHITE + saved.get(index)[0])
                .lore(TextFormat.GRAY + message("plan_load").resolve(player))
                .lore(TextFormat.GRAY + message("plan_drop").resolve(player))
                .role(MenuRole.ENTRY)
                .on(ClickKind.LEFT, (MenuClick click) -> {
                  MenuSheet.close(click);
                  load(player, chosen);
                })
                .on(ClickKind.RIGHT, (MenuClick click) -> {
                  forget(player, chosen);
                  open(player, back);
                }));
      }
      window.set(0, 1, MenuEntry.of(Id.minecraft("arrow"))
          .name(TextFormat.WHITE + message("back").resolve(player))
          .role(MenuRole.NAVIGATION)
          .on(ClickKind.LEFT, (MenuClick click) -> back.run()));
      AdaptApi.platform().menus().open(player, window.build());
    }
  }

  @ConfigDescription("A right click with the Mason's Template inside a generated structure copies the piece you stand in, and from level 2 keeps it as a plan in your Atlas.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest side of a copy at levels 1, 2 and 3, in blocks; a larger piece is cut down around you.", impact = "Higher values copy larger buildings.")
    int[] captureSideByLevel = {16, 24, 32};
    @ConfigDoc(value = "Plans kept in the Atlas at levels 1, 2 and 3.", impact = "Higher values keep more buildings to stamp later.")
    int[] planSlotsByLevel = {0, 3, 8};
    @ConfigDoc(value = "Largest stored plan, in bytes after compression.", impact = "Higher values keep larger plans and use more player data.")
    int planBytes = 49_152;
    @ConfigDoc(value = "Bytes allowed per plan for its name and list entry on top of the plan itself.", impact = "Rarely needs changing.")
    int planBytesOverhead = 256;
    @ConfigDoc(value = "Ticks the chalk outline of a copy stays up.", impact = "Higher values keep the outline longer.")
    int outlineTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
