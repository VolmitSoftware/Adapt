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
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Taming, third ability: a pet you tied to a fence post guards a chalk-ringed yard around the post and
 * goes after hostiles that cross into it.
 */
public final class ChalkLeash extends PairAbility<ChalkLeash.Config> {
  private static final Id GOAL = Id.adapt("architect/chalk_leash");
  private static final Id LEASH_KNOT = Id.minecraft("leash_knot");
  private static final int GOAL_PRIORITY = 3;
  private static final double PET_REACH = 48D;
  private static final String CHANNEL = "architect/chalk_leash";
  private static final Rgb ALARM = Rgb.of(0xFFF4C2);
  private static final int ALARM_TICKS = 24;
  private final Map<UUID, Tied> yards = new ConcurrentHashMap<>();
  private final Map<String, EntityRef> alarmed = new ConcurrentHashMap<>();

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
  public void unregister() {
    yards.clear();
    alarmed.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    yards.values().removeIf((Tied tied) -> !tied.pet().isValid() || tied.pet().isDead());
    alarmed.values().removeIf((EntityRef knot) -> !knot.isValid());
    long now = System.currentTimeMillis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      int level = player == null ? 0 : getActiveLevel(player);
      if (level > 0) {
        double radius = byLevel(getConfig().diameterByLevel, level) / 2D;
        AdaptApi.scheduler().runEntity(player, () -> {
          for (Yard yard : yards(player, radius)) {
            fire(player, null, yard.circle().center(), false, yard);
          }
        });
      }
    }
  }

  /** A yard around a fence post: its center at the knot and its radius. */
  record Circle(Loc center, double radius) {
    boolean holds(Loc at) {
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      return at.world() != null && at.world().equals(center.world()) && (dx * dx) + (dz * dz) <= radius * radius
          && Math.abs(at.y() - center.y()) <= 4D;
    }
  }

  /** A pet whose Stay goal walks it back into {@code circle}. */
  private record Tied(MobRef pet, Circle circle) {
  }

  /** One tied pet and the yard around the knot holding its lead. */
  private record Yard(MobRef pet, EntityRef knot, Circle circle) {
  }

  /** The player's standing pets nearby tied to a fence post, each with the yard around its knot. */
  private static List<Yard> yards(PlayerRef player, double radius) {
    AnimalOps animals = AdaptApi.platform().host().animals();
    List<EntityRef> near = player.world().entitiesIn(Box.around(player.location().position(), PET_REACH, PET_REACH, PET_REACH),
        (EntityRef entity) -> entity instanceof MobRef && TamePets.isOwnedPet(entity, player.uuid()));
    List<Yard> found = new ArrayList<>();
    for (EntityRef entity : near) {
      EntityRef knot = animals.isSitting(entity) ? null : animals.leashHolder(entity);
      if (knot != null && LEASH_KNOT.equals(knot.type())) {
        found.add(new Yard((MobRef) entity, knot, new Circle(knot.location(), radius)));
      }
    }
    return found;
  }

  @Override
  public Outcome run(BlockUse use) {
    Yard yard = context(Yard.class);
    PlayerRef owner = use.player();
    if (yard == null) {
      return Outcome.MISSED;
    }
    Circle circle = yard.circle();
    MobRef pet = yard.pet();
    EntityRef knot = yard.knot();
    LivingRef intruder = intruder(circle);
    boolean goals = ArchitectDeclarations.registered();
    if (goals) {
      yards.put(pet.uuid(), new Tied(pet, circle));
      AdaptApi.scheduler().runEntity(pet, () -> bind(pet));
    }
    String yardKey = owner.uuid() + ":" + knot.uuid();
    if (intruder == null) {
      alarmed.remove(yardKey);
    } else if (alarmed.putIfAbsent(yardKey, knot) == null) {
      ArchitectMarks.ring(owner, CHANNEL, yardKey, alarmCenter(circle, pet), circle.radius(),
          Math.max(16, (int) (circle.radius() * 8D)), ALARM, ALARM_TICKS);
    }
    if (intruder != null) {
      AdaptApi.scheduler().runEntity(pet, () -> pet.setTarget(intruder));
      return Outcome.INSTANT;
    }
    if (circle.holds(pet.location())) {
      return Outcome.MISSED;
    }
    if (!goals) {
      AdaptApi.scheduler().runEntity(pet, () -> pet.pathTo(circle.center(), 1.2D));
    }
    return Outcome.INSTANT;
  }

  /** Where the alarm ring lies: on the knot's x and z, at the ground the tied pet stands on. */
  static Loc alarmCenter(Circle circle, MobRef pet) {
    Loc center = circle.center();
    return new Loc(center.world(), center.x(), pet.location().y() + 0.05D, center.z());
  }

  private static @Nullable LivingRef intruder(Circle circle) {
    double reach = circle.radius();
    List<EntityRef> around = circle.center().world().entitiesIn(Box.around(circle.center().position(), reach, 6D, reach),
        (EntityRef entity) -> entity instanceof LivingRef && entity.has(EntityTrait.ENEMY));
    for (EntityRef entity : around) {
      if (circle.holds(entity.location())) {
        return (LivingRef) entity;
      }
    }
    return null;
  }

  private void bind(MobRef pet) {
    MobGoalsRef goals = pet.isValid() ? pet.goals() : null;
    if (goals != null && !goals.has(GOAL)) {
      goals.add(GOAL_PRIORITY, new Stay(pet, yards));
    }
  }

  /** Walks a tied pet back inside its yard whenever it has no target and stands outside. */
  private record Stay(MobRef pet, Map<UUID, Tied> yards) implements AdaptGoal {
    @Override
    public Id key() {
      return GOAL;
    }

    @Override
    public Set<GoalFlag> flags() {
      return EnumSet.of(GoalFlag.MOVE);
    }

    @Override
    public boolean shouldActivate() {
      Tied tied = yards.get(pet.uuid());
      if (tied == null) {
        return false;
      }
      AnimalOps animals = AdaptApi.platform().host().animals();
      EntityRef knot = animals.leashHolder(pet);
      if (knot == null || !LEASH_KNOT.equals(knot.type())) {
        yards.remove(pet.uuid());
        return false;
      }
      return pet.target() == null && !animals.isSitting(pet) && !tied.circle().holds(pet.location());
    }

    @Override
    public void tick() {
      Tied tied = yards.get(pet.uuid());
      if (tied != null) {
        pet.pathTo(tied.circle().center(), 1.2D);
      }
    }

    @Override
    public void stop() {
      pet.stopPathing();
    }
  }

  @ConfigDescription("A pet tied to a fence post guards a chalk-ringed yard around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the yard a tied pet guards at levels 1, 2 and 3, in blocks across.", impact = "Higher values guard bigger yards.")
    double[] diameterByLevel = {12D, 20D, 32D};
  }
}
