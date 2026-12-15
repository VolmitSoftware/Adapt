package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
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
    show(owner, player, at, color, flights, magic.brush(skill), magic.brush(partner), true);
    show(owner, player, at, color, flights, magic.brush(skill), magic.brush(partner), false);
  }

  private static void show(ContentComponent owner, PlayerRef player, Loc at, Rgb color,
                           List<ProgressMagic.Flight> flights, PackLook brush, PackLook answer, boolean pack) {
    Predicate<PlayerRef> audience = pack ? PackLook::viewer : PackLook::plainViewer;
    if (!DisplayRig.anyViewer(at, REACH, audience)) {
      return;
    }
    int ticks = flights.stream().mapToInt(ProgressMagic.Flight::end).max().orElseThrow() + 10;
    DisplayRig rig = DisplayRig.open(owner, at, REACH, ticks + 20, FxKind.AESTHETIC, player, audience);
    if (rig == null) {
      return;
    }
    RigTimeline timeline = RigTimeline.on(rig).length(ticks);
    for (ProgressMagic.Flight flight : flights) {
      PackLook tip = flight.gold() && answer != PackLook.STAR ? answer : brush;
      Rgb tint = flight.gold() || color == null ? Rgb.of(ProgressMagic.GOLD) : color;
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
        Rgb shine = i % 2 == 0 ? Rgb.of(ProgressMagic.IVORY) : tint;
        timeline.motion(pack ? rig.item((i == 0 ? tip : PackLook.STAR).item(shine, 0), pose.at(0), Billboard.CENTER, LIT)
            : rig.block(i % 2 == 0 ? LIGHT : block, pose.at(0), LIT), pose);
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

  private record Glass(String name, double hue) {
  }
}
