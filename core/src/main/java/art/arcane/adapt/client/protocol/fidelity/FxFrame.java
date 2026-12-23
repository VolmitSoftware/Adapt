package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Frames of the {@code adapt:fx} channel, all server to client. Entities are named by their network id, with -1 for
 * none; colours are packed RGB, with -1 for none; positions are in the client's current world.
 */
public sealed interface FxFrame {
  int NO_ENTITY = -1;
  int NO_COLOR = -1;
  /** Cue argument with the look of the player who caused a cue at a bare position. */
  String CAUSE_LOOK = "cause_look";

  int opcode();

  /** One emitter shape at {@code at}. {@code partner} is the second skill of a pair ability, for palette blending. */
  record Shape(Id skill, Id partner, Vec3 at, FxShape shape, int color, boolean forced) implements FxFrame {
    @Override
    public int opcode() {
      return 1;
    }
  }

  /** A one-shot cue at a position, or on an entity when {@code entityId} is set. */
  record Cue(Id cue, Id skill, Vec3 at, int entityId, FxArgs args) implements FxFrame {
    @Override
    public int opcode() {
      return 2;
    }
  }

  /** Starts a cue that follows an entity; {@code handle} names it in later frames. */
  record CueAttach(int handle, Id cue, Id skill, int entityId, FxArgs args) implements FxFrame {
    @Override
    public int opcode() {
      return 3;
    }
  }

  record CueUpdate(int handle, FxArgs args) implements FxFrame {
    @Override
    public int opcode() {
      return 4;
    }
  }

  record CueEnd(int handle) implements FxFrame {
    @Override
    public int opcode() {
      return 5;
    }
  }

  /**
   * Adds or replaces a private mark. BOX spans {@code a} to {@code a + b}, and AREA spans it as a work area: faces,
   * edges, corners and ground footprint, drawn as the area being edited when {@code alpha} is 1; LINE runs from
   * {@code a} to {@code b};
   * GHOST draws {@code blockState} at {@code a}; ENTITY outlines {@code entityId}. TEXT floats {@code text} (lines
   * split by newline) at {@code a}, or beside {@code entityId} when set; HEALTH_BAR draws a bar over {@code entityId}
   * with a notch at {@code value}; EDGE and COMPASS point at {@code a} from the HUD. {@code durationTicks} 0 stays.
   */
  record Mark(String channel, String key, Kind kind, Vec3 a, Vec3 b, int entityId, String blockState, int color,
              float alpha, float width, boolean filled, boolean throughWalls, int durationTicks, String text,
              float value) implements FxFrame {
    public enum Kind {
      BOX, LINE, GHOST, ENTITY, TEXT, HEALTH_BAR, EDGE, COMPASS, AREA
    }

    /** A shape mark with no text or value. */
    public Mark(String channel, String key, Kind kind, Vec3 a, Vec3 b, int entityId, String blockState, int color,
                float alpha, float width, boolean filled, boolean throughWalls, int durationTicks) {
      this(channel, key, kind, a, b, entityId, blockState, color, alpha, width, filled, throughWalls, durationTicks,
          null, 0.0F);
    }

    @Override
    public int opcode() {
      return 6;
    }
  }

  /** Clears one key of a channel, or the whole channel when {@code key} is empty. */
  record MarkClear(String channel, String key) implements FxFrame {
    @Override
    public int opcode() {
      return 7;
    }
  }

  /** Starts a screen effect; {@code holdTicks} below 0 holds until {@link ScreenFxStop}. */
  record ScreenFx(Id effect, float strength, int fadeInTicks, int holdTicks, int fadeOutTicks, int color)
      implements FxFrame {
    @Override
    public int opcode() {
      return 8;
    }
  }

  record ScreenFxStop(Id effect) implements FxFrame {
    @Override
    public int opcode() {
      return 9;
    }
  }

  /** Shows a static layer on an entity; {@code item} is the carried item's id or null, {@code look} how it draws. */
  record Layer(int entityId, Id layer, int value, int color, Id item, int durationTicks, LayerLook look)
      implements FxFrame {
    @Override
    public int opcode() {
      return 10;
    }
  }

  /** Hides one layer of an entity, or all of them when {@code layer} is null. */
  record LayerClear(int entityId, Id layer) implements FxFrame {
    @Override
    public int opcode() {
      return 11;
    }
  }

  /** Destroy-stage progress along {@code ordered}, paced as the server breaks them. */
  record BreakWave(int breakerEntityId, List<BlockPos> ordered, int blocksPerTick, int stageTicks)
      implements FxFrame {
    @Override
    public int opcode() {
      return 12;
    }
  }

  /** A shockwave; a non-zero horizontal {@code direction} limits it to a cone of {@code coneDegrees}. */
  record Shock(Vec3 center, double radius, double strength, int travelTicks, Vec3 direction, double coneDegrees)
      implements FxFrame {
    public Shock(Vec3 center, double radius, double strength, int travelTicks) {
      this(center, radius, strength, travelTicks, Vec3.ZERO, 360.0D);
    }

    @Override
    public int opcode() {
      return 13;
    }
  }

  /**
   * Items flying from {@code from} to {@code to}, or to an entity when {@code toEntityId} is set: the item's model,
   * or experience orbs when {@code experience} is above 0 (then {@code item} is ignored). {@code end} picks where on the
   * entity they land and {@code orientation} how the model turns.
   */
  record FlyIn(Id item, int count, Vec3 from, Vec3 to, int toEntityId, int travelTicks, double arc, Id arriveSound,
               int experience, FlyInSpec.FlightEnd end, FlyInSpec.Orientation orientation) implements FxFrame {
    public FlyIn {
      Objects.requireNonNull(end, "end");
      Objects.requireNonNull(orientation, "orientation");
    }

    public FlyIn(Id item, int count, Vec3 from, Vec3 to, int toEntityId, int travelTicks, double arc,
                 Id arriveSound) {
      this(item, count, from, to, toEntityId, travelTicks, arc, arriveSound, 0, FlyInSpec.FlightEnd.HAND,
          FlyInSpec.Orientation.SPIN);
    }

    @Override
    public int opcode() {
      return 14;
    }
  }

  /**
   * Every hinted enchantment of one offer row of the open enchanting screen, for its tooltip. {@code icons} is empty
   * or holds one item id per clue, null where a clue has no icon.
   */
  record EnchantClues(int slot, List<Id> enchantments, List<Integer> levels, List<Id> icons) implements FxFrame {
    public EnchantClues {
      enchantments = List.copyOf(enchantments);
      levels = List.copyOf(levels);
      icons = Collections.unmodifiableList(new ArrayList<>(icons));
      if (enchantments.size() != levels.size()) {
        throw new IllegalArgumentException("one level per enchantment");
      }
      if (!icons.isEmpty() && icons.size() != enchantments.size()) {
        throw new IllegalArgumentException("one icon slot per enchantment");
      }
    }

    public EnchantClues(int slot, List<Id> enchantments, List<Integer> levels) {
      this(slot, enchantments, levels, List.of());
    }

    /** The icon item of clue {@code index}, or null. */
    public Id icon(int index) {
      return index < icons.size() ? icons.get(index) : null;
    }

    @Override
    public int opcode() {
      return 16;
    }
  }

  /** The tick scale of an entity, so the client paces its animation to match. */
  record TickScale(int entityId, double factor, int ticks) implements FxFrame {
    @Override
    public int opcode() {
      return 15;
    }
  }

  /** Shows or updates a HUD widget; the args are the widget's own, see {@code HudWidgets}. */
  record Hud(Id widget, FxArgs args) implements FxFrame {
    @Override
    public int opcode() {
      return 17;
    }
  }

  /** Removes a HUD widget; a null {@code key} removes every widget of that id. */
  record HudClear(Id widget, String key) implements FxFrame {
    @Override
    public int opcode() {
      return 18;
    }
  }

  /** Player state the client keeps for itself, such as draw zoom or attack charge, by {@code kind}. */
  record ClientState(Id kind, FxArgs args) implements FxFrame {
    @Override
    public int opcode() {
      return 19;
    }
  }

  /** The enchantment glint on one equipment slot of an entity, from strength {@code from} to {@code to}. */
  record Glint(int entityId, int slot, float from, float to, int ticks) implements FxFrame {
    @Override
    public int opcode() {
      return 20;
    }
  }

  /** A nameplate over an entity for this client only; a null {@code text} hides it. */
  record Nameplate(int entityId, String text, int ticks) implements FxFrame {
    @Override
    public int opcode() {
      return 21;
    }
  }

  /**
   * Draws an entity at {@code scales}, one per server tick from now, blended between them every frame. The last one
   * holds until the entity's own scale arrives at it.
   */
  record EntityTween(int entityId, List<Float> scales) implements FxFrame {
    public static final int MAX_SCALES = 255;

    public EntityTween {
      scales = List.copyOf(scales);
      if (scales.isEmpty() || scales.size() > MAX_SCALES) {
        throw new IllegalArgumentException("1 to " + MAX_SCALES + " scales");
      }
      for (Float scale : scales) {
        if (!Float.isFinite(scale) || scale <= 0.0F) {
          throw new IllegalArgumentException("scale " + scale);
        }
      }
    }

    @Override
    public int opcode() {
      return 22;
    }
  }
}
