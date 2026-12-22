package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The cells a Journeyman Golem job lays, in order, and the small record that rebuilds them after a restart. */
final class JourneymanPlan {
  private final Recipe recipe;
  private final @Nullable List<ArchitectPattern.Placement> stamp;
  private final @Nullable List<ChalkWandItem.Point> points;
  private final @Nullable WorldRef world;
  private final @Nullable BlockStateRef fill;

  private JourneymanPlan(Recipe recipe, @Nullable List<ArchitectPattern.Placement> stamp, @Nullable List<ChalkWandItem.Point> points,
                         @Nullable WorldRef world, @Nullable BlockStateRef fill) {
    this.recipe = recipe;
    this.stamp = stamp;
    this.points = points;
    this.world = world;
    this.fill = fill;
  }

  /** What a plan is built from; written on the golem so a restart picks the job up again. */
  static final class Recipe {
    String world;
    int x;
    int y;
    int z;
    MasonsTemplate.Data template;
    String mode;
    String plane;
    int[] points;
    String shape;
    int height;
    String block;
  }

  /** A job's recipe and how far it got. */
  static final class Saved {
    Recipe recipe;
    int next;
    int placed;
  }

  static JourneymanPlan template(MasonsTemplate.Data data, BlockRef anchor) {
    Recipe recipe = new Recipe();
    recipe.world = anchor.world().uid().toString();
    recipe.x = anchor.x();
    recipe.y = anchor.y();
    recipe.z = anchor.z();
    recipe.template = data;
    return new JourneymanPlan(recipe, data.pattern.placements(anchor, data.turns, data.mirror), null, null, null);
  }

  static @Nullable JourneymanPlan chalk(ChalkWandItem.WandData wand, ArchitectChalkFill.Shape shape, int height, double arcLimit,
                                        Id block, WorldRef world) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    if (state == null || wand.plan().isEmpty() || !world.uid().equals(wand.plan().worldId())) {
      return null;
    }
    Recipe recipe = new Recipe();
    recipe.world = world.uid().toString();
    recipe.mode = wand.mode().name();
    recipe.plane = wand.plan().plane().name();
    recipe.points = new int[wand.plan().points().size() * 3];
    for (int i = 0; i < wand.plan().points().size(); i++) {
      ChalkWandItem.Point point = wand.plan().points().get(i);
      recipe.points[i * 3] = point.x();
      recipe.points[i * 3 + 1] = point.y();
      recipe.points[i * 3 + 2] = point.z();
    }
    recipe.shape = shape.name();
    recipe.height = height;
    recipe.block = block.toString();
    return restore(recipe, arcLimit);
  }

  /** The plan {@code recipe} describes, or null when its world or block is gone. */
  static @Nullable JourneymanPlan restore(Recipe recipe, double arcLimit) {
    WorldRef world = recipe.world == null ? null : AdaptApi.platform().host().world(UUID.fromString(recipe.world));
    if (world == null) {
      return null;
    }
    if (recipe.template != null) {
      if (!recipe.template.hasPattern()) {
        return null;
      }
      BlockRef anchor = world.blockAt(recipe.x, recipe.y, recipe.z);
      return new JourneymanPlan(recipe, recipe.template.pattern.placements(anchor, recipe.template.turns, recipe.template.mirror),
          null, null, null);
    }
    BlockStateRef state = recipe.block == null ? null : AdaptApi.platform().host().items().blockState(Id.parse(recipe.block));
    if (state == null || recipe.points == null) {
      return null;
    }
    List<ChalkWandItem.Point> corners = new ArrayList<>();
    for (int i = 0; i + 2 < recipe.points.length; i += 3) {
      corners.add(new ChalkWandItem.Point(recipe.points[i], recipe.points[i + 1], recipe.points[i + 2]));
    }
    ChalkWandItem.Plan plan = new ChalkWandItem.Plan(world.uid(), corners, ChalkWandItem.Plane.valueOf(recipe.plane));
    List<ChalkWandItem.Point> filled = ArchitectChalkFill.fill(ChalkWandItem.Mode.valueOf(recipe.mode), plan,
        ArchitectChalkFill.Shape.valueOf(recipe.shape), recipe.height, 1, arcLimit);
    List<ChalkWandItem.Point> inside = new ArrayList<>(filled.size());
    for (ChalkWandItem.Point point : filled) {
      if (point.y() >= world.minHeight() && point.y() < world.maxHeight()) {
        inside.add(point);
      }
    }
    return new JourneymanPlan(recipe, null, inside, world, state);
  }

  Recipe recipe() {
    return recipe;
  }

  boolean isTemplate() {
    return stamp != null;
  }

  int size() {
    return stamp != null ? stamp.size() : points.size();
  }

  /** The block of cell {@code index}, or null while its chunk is not loaded. */
  @Nullable BlockRef block(int index) {
    if (stamp != null) {
      return stamp.get(index).block();
    }
    ChalkWandItem.Point point = points.get(index);
    return world.isChunkLoaded(point.x() >> 4, point.z() >> 4) ? world.blockAt(point.x(), point.y(), point.z()) : null;
  }

  BlockStateRef state(int index) {
    return stamp != null ? stamp.get(index).state() : fill;
  }
}
