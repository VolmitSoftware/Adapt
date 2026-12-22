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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class ArchitectSmartShape extends SimpleAdaptation<ArchitectSmartShape.Config> {
  private static final Rgb TURN_WARM = new Rgb(255, 214, 150);
  public static final Id ID = Id.adapt("architect/smart_shape");
  public static final PlayerPreference<Families> FAMILIES = PlayerPreference.of("families", Families.class, Families.ALL, List.of(
          new PlayerPreference.Choice<>(Families.ALL, Text.key("adapt.architectsmartshape.preferences.preference_families_all"), Id.minecraft("compass"), 1),
          new PlayerPreference.Choice<>(Families.DIRECTIONAL, Text.key("adapt.architectsmartshape.preferences.preference_families_directional"), Id.minecraft("piston"), 1),
          new PlayerPreference.Choice<>(Families.ROTATABLE, Text.key("adapt.architectsmartshape.preferences.preference_families_rotatable"), Id.minecraft("oak_sign"), 1),
          new PlayerPreference.Choice<>(Families.PILLARS, Text.key("adapt.architectsmartshape.preferences.preference_families_pillars"), Id.minecraft("oak_log"), 1))).labelled(Text.key("adapt.architectsmartshape.preferences.preference_families"));
  public static final PlayerPreference<CommonPreferences.Toggle> REVERSE = CommonPreferences.toggle("reverse", Text.key("adapt.architectsmartshape.preferences.preference_reverse"), CommonPreferences.Toggle.OFF);

  static final String FACING = "facing";
  static final String ROTATION = "rotation";
  static final String AXIS = "axis";
  /** Cardinal facings in clockwise yaw order. */
  static final List<String> YAW_ORDER = List.of("north", "east", "south", "west");
  static final List<String> ALL_FACES = List.of("north", "east", "south", "west", "up", "down");
  static final List<String> AXIS_ORDER = List.of("x", "y", "z");
  /** Vanilla sign rotation steps: 16 values of 22.5 degrees, 8 is north. */
  static final int ROTATION_STEPS = 16;
  private static final int NORTH_ROTATION = 8;
  private static final String ROTATION_LEDGER = "architect:smart-shape";

  private Subscription rotateKey = Subscription.NONE;

  public ArchitectSmartShape() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bricks"));
    setInterval(800);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("quartz_stairs"))
        .key("challenge_architect_smart_shape_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("quartz_stairs"))
            .key("challenge_architect_smart_shape_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_smart_shape_200", "architect.smart-shape.rotations", 200, 300);
    registerMilestone("challenge_architect_smart_shape_5k", "architect.smart-shape.rotations", 5000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, FAMILIES, REVERSE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.architect.smart_shape.lore1").resolve());
    v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.architect.smart_shape.lore2").resolve());
  }


  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.LEFT_CLICK_BLOCK && action != InteractAction.LEFT_CLICK_AIR) {
      return;
    }

    if (e.hand() != null && e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    if (!BindingRoute.vanilla(p, ArchitectDeclarations.BIND_ROTATE)) {
      if (action == InteractAction.LEFT_CLICK_BLOCK && emptyHand(p)
          && BindingRoute.down(p, ArchitectDeclarations.BIND_ROTATE)) {
        e.setCancelled(true);
      }
      return;
    }
    withAdaptedPlayer(p, () -> {
      if (!p.isSneaking() || !emptyHand(p)) {
        return;
      }
      BlockRef target = action == InteractAction.LEFT_CLICK_BLOCK ? e.clickedBlock() : p.targetBlock(5);
      if (target != null && rotate(p, target)) {
        e.setCancelled(true);
      }
    });
  }

  @Override
  protected void onRuntimeActivated() {
    rotateKey = BindingRoute.on(this, ArchitectDeclarations.BIND_ROTATE, this::pressed);
  }

  @Override
  public void unregister() {
    rotateKey.cancel();
    rotateKey = Subscription.NONE;
    super.unregister();
  }

  private void pressed(PlayerRef p) {
    withAdaptedPlayer(p, () -> {
      BlockRef target = p.targetBlock(5);
      if (target != null) {
        rotate(p, target);
      }
    });
  }

  private static boolean emptyHand(PlayerRef p) {
    ItemRef hand = p.inventory().mainHand();
    return !ItemKinds.isItem(hand) || hand.isEmpty();
  }

  private boolean rotate(PlayerRef p, BlockRef target) {
    if (!canBlockPlace(p, target.location())) {
      return false;
    }

    BlockStateRef data = target.state();
    Rotation rotation = turn(p, data);
    if (rotation == null) {
      return false;
    }
    int options = rotation.options();
    if (options <= 0) {
      fx(target.location().add(0.5, 0.5, 0.5), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p)
          .sound(Sounds.BLOCK_WOODEN_BUTTON_CLICK_OFF, 0.25f, 0.9f);
      return false;
    }

    List<BlockRef> plan = plan(p, target);
    List<BlockRef> run = plan.isEmpty() && masterworked(p) ? run(p, target, data) : List.of();
    target.setState(rotation.state(), true);
    for (BlockRef joined : run) {
      if (data.type().equals(joined.type())) {
        joined.setState(rotation.state(), true);
      }
    }
    for (BlockRef block : plan) {
      Rotation turned = block.pos().equals(target.pos()) ? null : turn(p, block.state());
      if (turned != null && turned.options() > 0 && canBlockPlace(p, block.location())
          && ProtectionProbes.attemptBlockPlaceProbe(p, block)) {
        block.setState(turned.state(), true);
      }
    }
    cue(target.location().add(0.5, 0.5, 0.5), FxCue.of(ArchitectDeclarations.Cues.ROTATE), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
          TradeLooks.frameRig(this, target.location().add(0.5D, 1.02D, 0.5D), Vec3.UP, TradeLooks.Frame.BLUEPRINT, 0.75D,
              0.5D, 0D, 8, TURN_WARM, FxKind.AESTHETIC, p);
          fallback.chord(Sounds.ITEM_AXE_STRIP, 0.45f, 1.8f, Sounds.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.4f, 1.6f);
        });
    if (CombatXp.claim(ROTATION_LEDGER, p, blockKey(target), 1D, 1D) > 0D) {
      xp(p, Math.max(getConfig().minXpPerRotate, options * getConfig().xpPerOrientationOption));
      addStat(p, "architect.smart-shape.rotations", 1);
    }
    Mutations.landed(this, p);
    return true;
  }

  /** One step of the player's turn for {@code data}, reversed when they prefer; null when their families skip it. */
  private Rotation turn(PlayerRef p, BlockStateRef data) {
    Families family = preference(p, FAMILIES);
    if ((family == Families.DIRECTIONAL && data.property(FACING) == null)
        || (family == Families.ROTATABLE && data.property(ROTATION) == null)
        || (family == Families.PILLARS && data.property(AXIS) == null)) {
      return null;
    }
    Rotation rotation = rotateData(data);
    int options = rotation.options();
    if (options > 1 && preferenceEnabled(p, REVERSE)) {
      for (int index = 1; index < options - 1; index++) {
        rotation = rotateData(rotation.state());
      }
    }
    return rotation;
  }

  /**
   * The Architect masterwork perk Master Plan: every block of the Chalk Line rectangle the player carries when
   * {@code target} lies in it, each turned one step of its own, paying no rotation XP; else none.
   */
  private List<BlockRef> plan(PlayerRef p, BlockRef target) {
    if (!(getSkill() instanceof SkillArchitect architect)) {
      return List.of();
    }
    List<BlockRef> plan = architect.masterPlan(p, ArchitectChalkLine.plannedWand(p));
    for (BlockRef block : plan) {
      if (block.pos().equals(target.pos())) {
        return plan;
      }
    }
    return List.of();
  }

  /**
   * Masterwork: the blocks joined to {@code target} in exactly its state where the player may build, which turn with it.
   * They pay no rotation XP of their own.
   */
  private List<BlockRef> run(PlayerRef p, BlockRef target, BlockStateRef data) {
    return ArchitectBuilds.connected(target, getConfig().masterworkRunBlocks, (BlockRef candidate) -> {
      BlockStateRef state = candidate.state();
      return data.type().equals(state.type()) && data.properties().equals(state.properties())
          && canBlockPlace(p, candidate.location());
    });
  }

  /** Keys the block for the once-per-window rotation ledger. */
  private static UUID blockKey(BlockRef block) {
    BlockPos pos = block.pos();
    return UUID.nameUUIDFromBytes((block.world().key() + ":" + pos.x() + "," + pos.y() + "," + pos.z())
        .getBytes(StandardCharsets.UTF_8));
  }

  /**
   * One rotation step: facing blocks spin around Y, signs step 22.5 degrees, pillars cycle their axes. The state is
   * unchanged and the option count zero when the block cannot turn.
   */
  public static Rotation rotateData(BlockStateRef data) {
    String facing = data.property(FACING);
    if (facing != null) {
      List<String> yawFaces = yawFaces(supportedValues(data, FACING, ALL_FACES));
      String next = nextYawFace(facing, yawFaces);
      if (next != null) {
        return new Rotation(data.with(FACING, next), yawFaces.size());
      }
    }

    String rotation = data.property(ROTATION);
    if (rotation != null) {
      return new Rotation(data.with(ROTATION, Integer.toString(nextRotation(parseRotation(rotation)))), ROTATION_STEPS);
    }

    String axis = data.property(AXIS);
    if (axis != null) {
      List<String> axes = supportedValues(data, AXIS, AXIS_ORDER);
      String next = nextAxis(axis, axes);
      if (next != null) {
        return new Rotation(data.with(AXIS, next), axes.size());
      }
    }

    return new Rotation(data, 0);
  }

  /** The candidate values the block state accepts for the property, in candidate order. */
  static List<String> supportedValues(BlockStateRef data, String property, List<String> candidates) {
    List<String> supported = new ArrayList<>(candidates.size());
    for (String candidate : candidates) {
      if (candidate.equals(data.with(property, candidate).property(property))) {
        supported.add(candidate);
      }
    }
    return List.copyOf(supported);
  }

  /** Rotation is a spin around Y, so only the cardinal faces a block supports are reachable. */
  static List<String> yawFaces(Collection<String> supported) {
    if (supported == null || supported.isEmpty()) {
      return List.of();
    }

    List<String> faces = new ArrayList<>(YAW_ORDER.size());
    for (String face : YAW_ORDER) {
      if (supported.contains(face)) {
        faces.add(face);
      }
    }

    return List.copyOf(faces);
  }

  /** Null for UP/DOWN facings: a spin around Y cannot move them, and forcing one detaches the block. */
  static String nextYawFace(String current, List<String> yawFaces) {
    if (yawFaces.size() < 2) {
      return null;
    }

    int index = yawFaces.indexOf(current);
    return index < 0 ? null : yawFaces.get((index + 1) % yawFaces.size());
  }

  /** Signs, banners and skulls yaw in vanilla 22.5 degree steps; anything unreadable restarts at north. */
  static int nextRotation(int current) {
    if (current < 0 || current >= ROTATION_STEPS) {
      return NORTH_ROTATION;
    }
    return (current + 1) % ROTATION_STEPS;
  }

  private static int parseRotation(String value) {
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException invalid) {
      return -1;
    }
  }

  /** Pillars have no upside down state, so every supported axis stays reachable. */
  static String nextAxis(String current, Collection<String> supported) {
    if (supported == null || supported.size() < 2) {
      return null;
    }

    int index = Math.max(0, AXIS_ORDER.indexOf(current));
    for (int offset = 1; offset < AXIS_ORDER.size(); offset++) {
      String candidate = AXIS_ORDER.get((index + offset) % AXIS_ORDER.size());
      if (!candidate.equals(current) && supported.contains(candidate)) {
        return candidate;
      }
    }

    return null;
  }

  /** A turned state and how many orientations the block offers, 0 when it cannot turn. */
  public record Rotation(BlockStateRef state, int options) {
  }

  /**
   * The {@code stair} state a walker going along {@code travel} climbs when {@code ascending} (facing the travel's
   * cardinal direction) or descends (facing back against it); the plain state when the travel is vertical.
   */
  public static BlockStateRef stairFacing(Id stair, Vec3 travel, boolean ascending) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(stair);
    String face = cardinal(travel);
    if (state == null || face == null) {
      return state;
    }
    return state.with(FACING, ascending ? face : YAW_ORDER.get((YAW_ORDER.indexOf(face) + 2) % YAW_ORDER.size()));
  }

  /** The cardinal face a horizontal heading points at, in YAW_ORDER; null for a vertical one. */
  static String cardinal(Vec3 heading) {
    double x = heading.x();
    double z = heading.z();
    if (Math.abs(x) < 1.0E-6D && Math.abs(z) < 1.0E-6D) {
      return null;
    }
    if (Math.abs(x) > Math.abs(z)) {
      return x > 0D ? "east" : "west";
    }
    return z > 0D ? "south" : "north";
  }

  @ConfigDescription("Sneak-left-click a block with an empty hand to rotate its orientation.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Min Xp Per Rotate for the Architect Smart Shape adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minXpPerRotate = 0.4;
    @ConfigDoc(value = "Controls Xp Per Orientation Option for the Architect Smart Shape adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerOrientationOption = 0.16;
    @ConfigDoc(value = "Most joined blocks in the same state a masterworked turn takes with the one turned.", impact = "Higher values turn longer runs at once.")
    int masterworkRunBlocks = 16;

    public Config() {
      baseCost = 1;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 1;
    }
  }

  public enum Families { ALL, DIRECTIONAL, ROTATABLE, PILLARS }
}
