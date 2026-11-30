package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Architect leading Taming, third ability: your standing pets inside a Chalk Line circle you drew stay inside it and
 * go after hostiles that cross into it.
 */
public final class ChalkLeash extends PairAbility<ChalkLeash.Config> {
  public ChalkLeash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().diameterByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> {
          Circle circle = circle(player);
          if (circle != null) {
            fire(player, null, circle.center(), false, circle);
          }
        });
      }
    }
  }

  /** A chalk circle: its center at the guide's height and its radius. */
  record Circle(Loc center, double radius) {
    boolean holds(Loc at) {
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      return at.world() != null && at.world().equals(center.world()) && (dx * dx) + (dz * dz) <= radius * radius
          && Math.abs(at.y() - center.y()) <= 4D;
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Circle circle = context(Circle.class);
    PlayerRef owner = use.player();
    if (circle == null || circle.radius() * 2D > byLevel(getConfig().diameterByLevel, use.level())) {
      return Outcome.MISSED;
    }
    double reach = circle.radius() + getConfig().strayReach;
    WorldRef world = circle.center().world();
    List<EntityRef> around = world.entitiesIn(Box.around(circle.center().position(), reach, 6D, reach),
        (EntityRef entity) -> entity instanceof LivingRef);
    LivingRef intruder = null;
    for (EntityRef entity : around) {
      if (entity.has(EntityTrait.ENEMY) && circle.holds(entity.location())) {
        intruder = (LivingRef) entity;
        break;
      }
    }
    boolean acted = false;
    for (EntityRef entity : around) {
      if (!(entity instanceof MobRef pet) || !TamePets.isOwnedPet(pet, owner.uuid())
          || AdaptApi.platform().host().animals().isSitting(pet)) {
        continue;
      }
      LivingRef target = intruder;
      if (target != null) {
        AdaptApi.scheduler().runEntity(pet, () -> pet.setTarget(target));
        acted = true;
      } else if (!circle.holds(pet.location())) {
        AdaptApi.scheduler().runEntity(pet, () -> pet.pathTo(circle.center(), 1.2D));
        acted = true;
      }
    }
    return acted ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static @Nullable Circle circle(PlayerRef player) {
    WandData wand = ArchitectChalkLine.plannedWand(player);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (wand == null || chalk == null || wand.tool() != ChalkWandItem.Tool.COMPASS) {
      return null;
    }
    List<Point> points = chalk.guide(player, wand);
    return points.isEmpty() ? null : circleOf(player.world(), points);
  }

  static Circle circleOf(WorldRef world, List<Point> points) {
    double x = 0D;
    double y = 0D;
    double z = 0D;
    for (Point point : points) {
      x += point.x() + 0.5D;
      y += point.y();
      z += point.z() + 0.5D;
    }
    Loc center = new Loc(world, x / points.size(), y / points.size(), z / points.size());
    double radius = 0D;
    for (Point point : points) {
      double dx = point.x() + 0.5D - center.x();
      double dz = point.z() + 0.5D - center.z();
      radius = Math.max(radius, Math.sqrt((dx * dx) + (dz * dz)));
    }
    return new Circle(center, radius);
  }

  @ConfigDescription("Your standing pets stay inside a Chalk Line circle you drew and guard it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest circle that holds pets at levels 1, 2 and 3, in blocks across.", impact = "Higher values guard bigger yards.")
    double[] diameterByLevel = {6D, 10D, 16D};
    @ConfigDoc(value = "How far outside the circle a stray pet is still brought back, in blocks.", impact = "Higher values fetch pets from farther away.")
    double strayReach = 12D;
  }
}
