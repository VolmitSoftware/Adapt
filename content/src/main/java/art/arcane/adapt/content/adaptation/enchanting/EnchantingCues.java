package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.EnchantOffer;
import art.arcane.adapt.api.world.EnchantOffersPort;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Enchanting's cue, layer, fly-in and table-offer calls, each with what it does today as the fallback. */
public final class EnchantingCues {
  /** A stream cue's arguments besides its streams: the particle, the count and the tint. */
  private static final int STREAM_HEADER = 3;
  /** Each stream's arguments: its x, y and z offsets and its point count. */
  private static final int STREAM_ENTRIES = 4;
  /** As many glyph streams as fit in one cue's arguments. */
  static final int MAX_STREAMS = (FxArgs.MAX_ENTRIES - STREAM_HEADER) / STREAM_ENTRIES;
  private static final int STREAM_POINTS = 6;

  private EnchantingCues() {
  }

  public static void play(ContentComponent owner, Loc at, Id cue, FxArgs args, FxPriority priority,
                          @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, FxKind.AESTHETIC, cause, fallback);
  }

  public static void play(ContentComponent owner, EntityRef at, Id cue, FxArgs args, FxPriority priority,
                          @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, FxKind.AESTHETIC, cause, fallback);
  }

  /** Whether declared items and components are registered game content here. */
  public static boolean registered() {
    return Declarations.registered();
  }

  /** Whether the table offers a player sees are the real menu offers here. */
  public static boolean realOffers() {
    return EnchantOffersPort.current().available();
  }

  /**
   * Writes the offers into the player's open table, so the screen shows and the button grants exactly these; false
   * where offers are only hints and the caller remembers its picks.
   */
  public static boolean commit(PlayerRef player,
                               List<art.arcane.adapt.platform.event.inventory.EnchantOffer> offers) {
    return commit(player, offers, null, Set.of());
  }

  /** As {@link #commit(PlayerRef, List)}, drawing {@code icon} beside the clue of each row in {@code marked}. */
  public static boolean commit(PlayerRef player, List<art.arcane.adapt.platform.event.inventory.EnchantOffer> offers,
                               @Nullable Id icon, Set<Integer> marked) {
    EnchantOffersPort port = EnchantOffersPort.current();
    if (!port.available() || offers == null) {
      return false;
    }
    List<EnchantOffer> real = new ArrayList<>(Math.min(3, offers.size()));
    for (int slot = 0; slot < offers.size() && slot < 3; slot++) {
      art.arcane.adapt.platform.event.inventory.EnchantOffer offer = offers.get(slot);
      if (offer != null) {
        real.add(icon != null && marked.contains(slot)
            ? new EnchantOffer(slot, offer.cost(), List.of(new EnchantOffer.Clue(offer.enchantment(), offer.level(), icon)))
            : new EnchantOffer(slot, offer.cost(), offer.enchantment(), offer.level()));
      }
    }
    return port.setOffers(player, real);
  }

  /**
   * Keeps at most {@code clues} enchantments in each row's tooltip of the table the player has open, the first being the
   * vanilla hint; false where offers are not real.
   */
  public static boolean revealClues(PlayerRef player, int clues) {
    EnchantOffersPort port = EnchantOffersPort.current();
    if (!port.available()) {
      return false;
    }
    List<EnchantOffer> open = port.offers(player);
    if (open.isEmpty()) {
      return false;
    }
    List<EnchantOffer> shown = new ArrayList<>(open.size());
    for (EnchantOffer offer : open) {
      List<EnchantOffer.Clue> kept = offer.clues().subList(0, Math.min(Math.max(1, clues), offer.clues().size()));
      shown.add(new EnchantOffer(offer.slot(), offer.levelCost(), kept));
    }
    return port.setOffers(player, shown);
  }

  /**
   * Reseeds the player's enchanting and flips the rows of the table they have open to the new real offers; false where
   * no table is open or offers are not real, so the caller reseeds itself.
   */
  public static boolean rerollOpenTable(PlayerRef player) {
    EnchantOffersPort port = EnchantOffersPort.current();
    return port.available() && port.reroll(player);
  }

  /**
   * The vanilla shelf-to-table glyph stream from each real source of table power, drawn by the client in the
   * source's own style; {@code fallback} draws for clients without the cue.
   */
  public static void glyphStreams(ContentComponent owner, BlockRef table, List<Vec3> sources, String style,
                                  @Nullable Rgb tint, @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Loc top = table.center().add(0D, 0.5D, 0D);
    play(owner, top, EnchantingDeclarations.CUE_GLYPH_STREAM, streamArgs(top.position(), sources, style, tint),
        FxPriority.AMBIENT, cause, fallback);
  }

  static FxArgs streamArgs(Vec3 anchor, List<Vec3> sources, String style, @Nullable Rgb tint) {
    int count = Math.min(sources.size(), MAX_STREAMS);
    FxArgs.Builder args = FxArgs.builder().id("p", styleParticle(style)).integer("count", count);
    if (tint != null) {
      args.color("tint", tint);
    }
    for (int index = 0; index < count; index++) {
      Vec3 source = sources.get(index);
      args.number("x" + index, source.x() - anchor.x())
          .number("y" + index, source.y() - anchor.y())
          .number("z" + index, source.z() - anchor.z())
          .integer("n" + index, STREAM_POINTS);
    }
    return args.build();
  }

  /** The particle a named stream style draws with. */
  static Id styleParticle(String style) {
    return switch (style) {
      case "ember" -> AdaptParticles.EMBER.type();
      case "bubble" -> AdaptParticles.BUBBLE_STREAM.type();
      case "pollen" -> AdaptParticles.POLLEN.type();
      case "rift" -> AdaptParticles.POCKET_RIFT.type();
      case "lapis" -> AdaptParticles.LAPIS_MOTE.type();
      case "sand" -> AdaptParticles.SAND_GRAIN.type();
      default -> AdaptParticles.GLYPH.type();
    };
  }

  /**
   * A short stream that leaves {@code from} as {@code spark} and flows into {@code to} as {@code stream}, tinted when
   * {@code tint} is set: what feeds a book's Echo bar, a slot or a table. The cue and {@code fallback} play at
   * {@code anchor}.
   */
  public static void feed(ContentComponent owner, Loc anchor, Loc from, Loc to, Id spark, Id stream, @Nullable Rgb tint,
                          FxPriority priority, @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    play(owner, anchor, EnchantingDeclarations.CUE_FEED, feedArgs(anchor, from, to, spark, stream, tint), priority,
        cause, fallback);
  }

  static FxArgs feedArgs(Loc anchor, Loc from, Loc to, Id spark, Id stream, @Nullable Rgb tint) {
    double fx = from.x() - anchor.x();
    double fy = from.y() - anchor.y();
    double fz = from.z() - anchor.z();
    double dx = to.x() - from.x();
    double dy = to.y() - from.y();
    double dz = to.z() - from.z();
    FxArgs.Builder args = FxArgs.builder().id("spark", spark).id("p", stream)
        .number("x0", fx).number("y0", fy).number("z0", fz)
        .number("x1", fx + dx / 3D).number("y1", fy + dy / 3D + 0.25D).number("z1", fz + dz / 3D)
        .number("x2", fx + dx * 2D / 3D).number("y2", fy + dy * 2D / 3D + 0.2D).number("z2", fz + dz * 2D / 3D)
        .number("x3", fx + dx).number("y3", fy + dy).number("z3", fz + dz);
    if (tint != null) {
      args.color("tint", tint);
    }
    return args.build();
  }

  /** Arguments naming where the player looks, for a cue drawn at their eyes in front of the held item. */
  public static FxArgs facing(PlayerRef player) {
    return FxArgs.builder().vector("direction", player.location().direction()).build();
  }

  /** The top centre of the block whose menu the player has open; the player's eyes when no block is open. */
  public static Loc menuTop(PlayerRef player) {
    Loc block = player.openMenuLocation();
    return block == null ? player.eyeLocation() : block.add(0.5D, 1.0D, 0.5D);
  }

  /** Where the item in {@code hand} sits for a cue: a little in front of the chest, on that hand's side. */
  public static Loc handPoint(PlayerRef player, Hand hand) {
    Loc at = player.location();
    double yaw = Math.toRadians(at.yaw());
    double side = hand == Hand.OFF_HAND ? 0.35D : -0.35D;
    double forwardX = -Math.sin(yaw);
    double forwardZ = Math.cos(yaw);
    return at.add(forwardX * 0.4D + forwardZ * side, 1.1D, forwardZ * 0.4D - forwardX * side);
  }

  /**
   * The table's book snaps shut, spins and reopens while the glyph stream reshuffles; {@code feed} is the particle of
   * what paid for it, crumbling into the table.
   */
  public static void reroll(ContentComponent owner, Loc tableTop, Id feed, @Nullable PlayerRef cause,
                            Consumer<FxEmitter> fallback) {
    play(owner, tableTop, EnchantingDeclarations.CUE_REROLL, FxArgs.builder().id("feed", feed).build(),
        FxPriority.TRANSITION, cause, fallback);
  }

  public static boolean layer(EntityRef entity, LayerSpec spec) {
    LayerPort layers = LayerPort.current();
    return layers.available() && layers.show(entity, spec);
  }

  public static void hideLayer(EntityRef entity, Id layer) {
    LayerPort layers = LayerPort.current();
    if (layers.available()) {
      layers.hide(entity, layer);
    }
  }

  /** Flies an item sprite from {@code from} into {@code to}; false where fly-ins are not drawn. */
  public static boolean flyIn(ItemRef item, Loc from, EntityRef to) {
    FlyInPort flyIns = FlyInPort.current();
    return flyIns.available() && flyIns.fly(item, from, to, FlyInSpec.SINGLE);
  }
}
