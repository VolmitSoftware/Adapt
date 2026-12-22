package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import java.util.function.Predicate;

/** Fallbacks for the shared progression paths. Each flight needs seven brush strokes and five lights. */
final class ProgressDisplays {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final double REACH = 48D;
  private static final Vec3 CENTRE = new Vec3(0.5, 0.5, 0.5);
  private static final double GONE = 0.001;
  private static final Id LIGHT = Id.minecraft("ochre_froglight");
  private static final Id WITHERBOUND = Id.adapt("nether/witherbound");
  private static final List<Vec3> STORM_SPARKS = List.of(new Vec3(0.04, -0.06, 0.02), new Vec3(-0.03, -0.08, -0.03));
  /** Glass tiles laid round the rank seal on clients without the pack. */
  static final int SEAL_TILES = 10;
  private static final double SEAL_TILE_HEIGHT = 0.05;
  /** How far ahead of the player their own Masterwork plays, so it fills their view instead of crossing the camera. */
  static final double MASTERWORK_AHEAD = 4.5;
  private static final Glass[] HUES = {
      new Glass("red", 4D),
      new Glass("orange", 27D),
      new Glass("yellow", 47D),
      new Glass("lime", 85D),
      new Glass("cyan", 180D),
      new Glass("light_blue", 195D),
      new Glass("blue", 235D),
      new Glass("purple", 278D),
      new Glass("magenta", 306D),
      new Glass("pink", 342D)
  };

  private ProgressDisplays() {
  }

  static void play(ContentComponent owner, PlayerRef player, Loc at, Rgb color, ProgressMagic magic) {
    play(owner, player, at, color, magic, 1, null, null);
  }

  static void play(ContentComponent owner, PlayerRef player, Loc at, Rgb color,
                   ProgressMagic magic, int level, SkillPair pair, Id mastery) {
    Id skill = pair != null ? pair.lead() : owner == null ? null : owner.getId();
    Id partner = pair == null ? null : pair.partner();
    List<ProgressMagic.Flight> flights = mastery == null
        ? magic.flights(skill, level, partner) : ProgressMagic.mastery(skill, mastery);
    Shade own = shade(skill, color, magic, mastery);
    Shade gold = partner == null ? new Shade(Rgb.of(ProgressMagic.GOLD), Rgb.of(ProgressMagic.IVORY))
        : shade(partner, null, magic, null);
    boolean sealed = magic == ProgressMagic.LEVEL_UP
        && (WITHERBOUND.equals(mastery) || skill != null && SkillMaterial.find(skill).isPresent());
    Look look = new Look(own, gold, flights, magic.brush(skill), magic.brush(partner), sealed);
    if (magic == ProgressMagic.MASTERWORK && player != null) {
      Predicate<PlayerRef> actor = (PlayerRef viewer) -> viewer.uuid().equals(player.uuid());
      Loc ahead = ahead(at);
      show(owner, player, at, look, true, actor.negate());
      show(owner, player, at, look, false, actor.negate());
      show(owner, player, ahead, look, true, actor);
      show(owner, player, ahead, look, false, actor);
      return;
    }
    show(owner, player, at, look, true, (PlayerRef viewer) -> true);
    show(owner, player, at, look, false, (PlayerRef viewer) -> true);
  }

  /** Where the player's own Masterwork plays: {@link #MASTERWORK_AHEAD} blocks along their level look. */
  static Loc ahead(Loc at) {
    double yaw = Math.toRadians(at.yaw());
    return at.add(-Math.sin(yaw) * MASTERWORK_AHEAD, 0, Math.cos(yaw) * MASTERWORK_AHEAD);
  }

  /** One tile of the rank seal at {@code tick}: glass laid flat on the ring, tangent to it, gone outside the seal's life. */
  static Transform sealTile(int index, int tick, boolean pack) {
    double strength = ProgressMagic.sealStrength(tick);
    double radius = ProgressMagic.sealRadius(tick);
    double angle = Math.PI * 2 * index / SEAL_TILES;
    Vec3 middle = new Vec3(Math.cos(angle) * radius, 0.03 + SEAL_TILE_HEIGHT * 0.5, Math.sin(angle) * radius);
    Vec3 x = new Vec3(-Math.sin(angle), 0, Math.cos(angle));
    Quat turn = DisplayRig.basis(x, Vec3.UP, x.cross(Vec3.UP));
    double length = Math.max(GONE, strength * 2 * Math.PI * radius / SEAL_TILES * 0.82);
    Vec3 size = new Vec3(length, Math.max(GONE, SEAL_TILE_HEIGHT * strength), Math.max(GONE, ProgressMagic.SEAL_BAND * strength));
    return pack ? new Transform(middle, turn, size, Quat.IDENTITY) : DisplayRig.pinned(middle, turn, size, CENTRE);
  }

  /** The pack's ring laid at the feet, as wide as the seal at {@code tick}. */
  static Transform sealRing(int tick) {
    double strength = ProgressMagic.sealStrength(tick);
    double across = Math.max(GONE, 2 * ProgressMagic.sealRadius(tick) * Math.min(1, strength * 4));
    return new Transform(new Vec3(0, 0.03, 0), Quat.IDENTITY, new Vec3(across, 1, across), Quat.IDENTITY);
  }

  /**
   * The stroke and core colours of a flight. Rank and Masterwork strokes take the skill's {@link SkillMaterial} with a
   * lit core, Witherbound draws in nether crust with a soul core, and every other stroke keeps {@code palette} (gold
   * without one) with the ivory core.
   */
  static Shade shade(Id skill, Rgb palette, ProgressMagic magic, Id mastery) {
    if (WITHERBOUND.equals(mastery)) {
      return new Shade(SkillMaterial.NETHER_CRUST, SkillMaterial.NETHER_SOUL);
    }
    boolean wake = magic == ProgressMagic.LEVEL_UP || magic == ProgressMagic.MASTERWORK;
    SkillMaterial material = wake && skill != null ? SkillMaterial.find(skill).orElse(null) : null;
    if (material != null) {
      Rgb body = material.primary();
      return new Shade(body, Rgb.of(ProgressMagic.lit(body.packed())));
    }
    return new Shade(palette == null ? Rgb.of(ProgressMagic.GOLD) : palette, Rgb.of(ProgressMagic.IVORY));
  }

  /** The two electric sparks a STORM stroke throws where it ends, relative to the anchor; none for other wakes. */
  static List<Vec3> stormSparks(ProgressMagic.Flight flight) {
    if (flight.wake() != ProgressMagic.Wake.STORM) {
      return List.of();
    }
    Vec3 end = flight.point(flight.end());
    return STORM_SPARKS.stream().map(end::add).toList();
  }

  private static void show(ContentComponent owner, PlayerRef player, Loc at, Look look, boolean pack, Predicate<PlayerRef> who) {
    Shade own = look.own();
    Shade gold = look.gold();
    List<ProgressMagic.Flight> flights = look.flights();
    PackLook brush = look.brush();
    PackLook answer = look.answer();
    Predicate<PlayerRef> tier = pack ? PackLook::viewer : PackLook::plainViewer;
    Predicate<PlayerRef> audience = tier.and(who);
    if (!DisplayRig.anyViewer(at, REACH, audience)) {
      return;
    }
    int ticks = Math.max(look.sealed() ? ProgressMagic.SEAL_TICKS : 0,
        flights.stream().mapToInt(ProgressMagic.Flight::end).max().orElseThrow() + 10);
    DisplayRig rig = DisplayRig.open(owner, at, REACH, ticks + 20, FxKind.AESTHETIC, player, audience);
    if (rig == null) {
      return;
    }
    RigTimeline timeline = RigTimeline.on(rig).length(ticks);
    if (look.sealed()) {
      Rgb tint = own.stroke();
      if (pack) {
        ItemRef ring = PackLook.EDGE_RING.item(tint, 0);
        if (ring != null) {
          timeline.motion(rig.item(ring, sealRing(0), Billboard.FIXED, LIT), ProgressDisplays::sealRing);
        }
      } else {
        Id block = glass(tint);
        for (int i = 0; i < SEAL_TILES; i++) {
          int index = i;
          RigTimeline.Pose pose = tick -> sealTile(index, tick, false);
          timeline.motion(rig.block(block, pose.at(0), LIT), pose);
        }
      }
    }
    for (ProgressMagic.Flight flight : flights) {
      PackLook tip = flight.gold() && answer != PackLook.STAR ? answer : brush;
      Shade shade = flight.gold() ? gold : own;
      Rgb tint = shade.stroke();
      Id block = glass(tint);
      for (int i = 0; i < ProgressMagic.TRAIL_TICKS; i++) {
        int lag = i;
        RigTimeline.Pose pose = tick -> stroke(flight, lag, tick, pack);
        timeline.motion(pack ? rig.item(PackLook.STRAND.item(tint, 0), pose.at(0), Billboard.FIXED, LIT)
            : rig.block(block, pose.at(0), LIT), pose);
      }
      for (int i = 0; i < ProgressMagic.SPARKS; i++) {
        int index = i;
        RigTimeline.Pose pose = tick -> light(flight.spark(index, tick), pack);
        Rgb shine = i % 2 == 0 ? shade.core() : tint;
        timeline.motion(pack ? rig.item((i == 0 ? tip : PackLook.STAR).item(shine, 0), pose.at(0), Billboard.CENTER, LIT)
            : rig.block(i % 2 == 0 ? LIGHT : block, pose.at(0), LIT), pose);
      }
      List<Vec3> sparks = stormSparks(flight);
      if (!sparks.isEmpty()) {
        timeline.at(flight.end(), () -> spark(at, sparks, audience));
      }
    }
    timeline.start();
  }

  static Transform stroke(ProgressMagic.Flight flight, int lag, int tick, boolean pack) {
    Vec3 a = flight.trailPoint(tick, lag + 1);
    Vec3 b = flight.trailPoint(tick, lag);
    Vec3 axis = b.subtract(a);
    double length = axis.length();
    Vec3 y = length > 1E-6 ? axis.normalize() : Vec3.UP;
    Vec3 x = (Math.abs(y.z()) > 0.98 ? Vec3.UP : new Vec3(0, 0, 1)).cross(y).normalize();
    Quat turn = DisplayRig.basis(x, y, x.cross(y));
    Vec3 middle = a.add(b).multiply(0.5);
    double width = length > 1E-6 ? flight.thickness(tick, lag + 0.5) : 0;
    double breadth = Math.max(GONE, width * (pack ? 1 : 0.94));
    Vec3 size = new Vec3(breadth, Math.max(GONE, length + width * 0.22), breadth);
    return pack ? new Transform(middle, turn, size, Quat.IDENTITY) : DisplayRig.pinned(middle, turn, size, CENTRE);
  }

  static Transform light(ProgressMagic.Spark spark, boolean pack) {
    double s = Math.max(GONE, spark.size());
    Quat spin = Quat.axisAngle(0, 0, 1, (float) spark.turn());
    if (pack) {
      return new Transform(spark.at(), spin, new Vec3(s, s, s), Quat.IDENTITY);
    }
    return DisplayRig.pinned(spark.at(), spin, new Vec3(s * 0.32, s * 0.54, s * 0.32), CENTRE);
  }

  /** The stained glass closest in hue to {@code color}; greys by brightness when it has little colour. */
  static Id glass(Rgb color) {
    if (color == null) {
      return Id.minecraft("white_stained_glass");
    }
    double red = color.red() / 255D;
    double green = color.green() / 255D;
    double blue = color.blue() / 255D;
    double max = Math.max(red, Math.max(green, blue));
    double min = Math.min(red, Math.min(green, blue));
    double chroma = max - min;
    if (max <= 0D || chroma / max < 0.2D) {
      String grey = max > 0.8D ? "white" : max > 0.5D ? "light_gray" : max > 0.2D ? "gray" : "black";
      return Id.minecraft(grey + "_stained_glass");
    }
    double hue;
    if (max == red) {
      hue = 60D * (((green - blue) / chroma) % 6D);
    } else if (max == green) {
      hue = 60D * (((blue - red) / chroma) + 2D);
    } else {
      hue = 60D * (((red - green) / chroma) + 4D);
    }
    hue = (hue + 360D) % 360D;
    Glass best = HUES[0];
    double bestDistance = Double.MAX_VALUE;
    for (Glass candidate : HUES) {
      double distance = Math.abs(candidate.hue() - hue);
      distance = Math.min(distance, 360D - distance);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = candidate;
      }
    }
    return Id.minecraft(best.name() + "_stained_glass");
  }

  private static void spark(Loc at, List<Vec3> sparks, Predicate<PlayerRef> audience) {
    WorldRef world = at.world();
    if (world == null || !world.isLoaded()) {
      return;
    }
    double reachSquared = REACH * REACH;
    for (PlayerRef viewer : world.players()) {
      Loc stands = viewer.location();
      if (stands == null || stands.distanceSquared(at) > reachSquared || !audience.test(viewer)) {
        continue;
      }
      for (Vec3 spark : sparks) {
        AdaptApi.platform().fx().particle(viewer, Particles.ELECTRIC_SPARK, at.x() + spark.x(), at.y() + spark.y(),
            at.z() + spark.z(), 1, 0, 0, 0, 0, false);
      }
    }
  }

  record Shade(Rgb stroke, Rgb core) {
  }

  /** Everything one rig of a flourish draws: the two shades, the strokes, their tips and whether a rank seal lies under them. */
  private record Look(Shade own, Shade gold, List<ProgressMagic.Flight> flights, PackLook brush, PackLook answer, boolean sealed) {
  }

  private record Glass(String name, double hue) {
  }
}
