package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.content.adaptation.discovery.InsightTier;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** What Pathfinder and Watchful Frames share: reading a creature at the viewer's Insight tier and marking it for them alone. */
final class SurveyKit {
  private static final Set<Id> SPAWNERS = Set.of(Id.minecraft("spawner"), Id.minecraft("trial_spawner"), Id.minecraft("vault"));
  private static final String[] DIRECTIONS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

  private SurveyKit() {
  }

  /** The Insight detail the player's Insight level gives, the base readout without it. */
  static InsightTier tier(PlayerRef player) {
    DiscoveryInsight insight = PairAbility.owned(DiscoveryInsight.ID, DiscoveryInsight.class);
    if (insight == null || !insight.isEnabled()) {
      return InsightTier.BASE;
    }
    int level = Mutations.level(insight, (Adaptation<?> a) -> a.getActiveLevel(player));
    return level <= 0 ? InsightTier.BASE : InsightTier.of(insight.getLevelPercent(level), true);
  }

  /** The one line Insight shows {@code viewer} about {@code mob}. */
  static String readout(PlayerRef viewer, LivingRef mob) {
    return InsightLens.actionBar(viewer, mob, tier(viewer));
  }

  static boolean hostile(LivingRef mob) {
    return mob.has(EntityTrait.ENEMY) || mob.has(EntityTrait.MONSTER);
  }

  /**
   * Outlines {@code mob} for {@code viewer} alone for {@code ticks}, through walls, with its readout pinned beside it on
   * clients that draw marks. The glow stands in where they do not. True when the pinned readout was drawn.
   */
  static boolean mark(PairAbility<?> owner, GlowLayer layer, PlayerRef viewer, LivingRef mob, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    if (marks.renders(viewer)) {
      String channel = owner.getId().toString();
      marks.entity(channel, mob.uuid().toString(), viewer, mob, MarkStyle.outline(color).seenThroughWalls(), ticks);
      return marks.entityText(channel, "read-" + mob.uuid(), viewer, mob, List.of(readout(viewer, mob)),
          MarkStyle.outline(color).seenThroughWalls(), ticks);
    }
    ViewerGlowPort.current().setFor(layer, mob, viewer, color, ticks);
    return false;
  }

  /** Living creatures within {@code radius} of {@code center}, never players or armor stands, at most {@code max}. */
  static List<LivingRef> creatures(Loc center, double radius, int max) {
    Vec3 middle = center.position();
    double reach = radius * radius;
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : center.world().entitiesIn(Box.around(middle, radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef)
            && !candidate.has(EntityTrait.ARMOR_STAND) && candidate.location().position().distanceSquared(middle) <= reach)) {
      LivingRef living = (LivingRef) entity;
      if (!living.isDead() && found.size() < max) {
        found.add(living);
      }
    }
    return found;
  }

  /** Spawners, trial spawners and vaults, and any container still holding its unrolled loot table. */
  static boolean shows(BlockRef block) {
    return SPAWNERS.contains(block.type()) || LootPort.current().lootTable(block) != null;
  }

  static boolean spawner(BlockRef block) {
    return SPAWNERS.contains(block.type());
  }

  /** The eight-point compass name of the horizontal way {@code offset} points. */
  static String direction(Vec3 offset) {
    double yaw = Math.toDegrees(Math.atan2(-offset.x(), offset.z()));
    int index = (int) Math.floorMod(Math.round(yaw / 45D), 8L);
    return DIRECTIONS[index];
  }

  /** Whether {@code mob} could be seen by {@code player} now: inside the view cone and with no block in the way. */
  static boolean seen(PlayerRef player, LivingRef mob, double halfAngleDegrees) {
    Loc eye = player.eyeLocation();
    Vec3 to = mob.location().add(0D, mob.height() * 0.5D, 0D).position().subtract(eye.position());
    double distance = to.length();
    if (distance < 1.0E-3D) {
      return true;
    }
    Vec3 line = to.multiply(1D / distance);
    if (line.dot(eye.direction().normalize()) < Math.cos(Math.toRadians(halfAngleDegrees))) {
      return false;
    }
    return player.world().rayTraceBlock(eye.position(), line, distance, false) == null;
  }

  static boolean online(PlayerRef player) {
    return player != null && player.isOnline() && AdaptApi.isRunning();
  }
}
