package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.adaptation.ranged.RangedForce;
import art.arcane.adapt.content.adaptation.ranged.RangedPiercing;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Ranged, first ability: your Guardian and iron golems shoot arrows from your inventory at hostile
 * mobs, hitting harder with your Force Shot, passing through with Arrow Piercing, and with Arrow Recovery some spent
 * arrows come back to you.
 */
public final class ArcherGolems extends PairAbility<ArcherGolems.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id SHOT = Id.minecraft("arrow");
  private final Map<UUID, Long> nextVolley = playerState();

  public ArcherGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().shotMillisByLevel, level), 1), 3);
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
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> volley(player, now));
      }
    }
  }

  void volley(PlayerRef player, long now) {
    int level = getActiveLevel(player);
    if (level <= 0 || now < nextVolley.getOrDefault(player.uuid(), 0L) || player.inventory().first(ARROW) < 0) {
      return;
    }
    nextVolley.put(player.uuid(), now + byLevel(getConfig().shotMillisByLevel, level));
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    Loc at = owner.location();
    List<GolemHandle> archers = Golems.near(owner, getConfig().escortRadius, (GolemHandle h) -> GolemCombat.enabled(h)
        && (h.body() == GolemBody.IRON || Golems.runs(h, GolemCoreType.GUARDIAN)));
    archers.sort(Comparator.comparingDouble((GolemHandle h) -> h.entity().location().distanceSquared(at)));
    int force = Golems.level(RangedForce.ID, owner);
    int pierce = Math.min(getConfig().maxPierced, Golems.level(RangedPiercing.ID, owner));
    int recovery = Golems.level(RangedArrowRecovery.ID, owner);
    double damage = getConfig().arrowDamage * (1D + getConfig().forceBonusPerLevel * force);
    double range = byLevel(getConfig().rangeByLevel, use.level());
    int shots = 0;
    for (GolemHandle archer : archers.subList(0, Math.min(archers.size(), byLevel(getConfig().golemsByLevel, use.level())))) {
      MobRef golem = archer.entity();
      LivingRef target = target(owner, golem, range);
      if (target == null || owner.inventory().removeItem(ARROW, 1) < 1) {
        continue;
      }
      shots++;
      List<LivingRef> struck = new ArrayList<>();
      struck.add(target);
      struck.addAll(behind(owner, golem, target, pierce));
      for (LivingRef hit : struck) {
        AdaptApi.scheduler().runEntity(hit, () -> hit.damage(damage, SHOT, golem));
      }
      if (recovery > 0 && ThreadLocalRandom.current().nextDouble() < getConfig().recoveryChancePerLevel * recovery) {
        owner.inventory().addItem(AdaptApi.platform().host().items().create(ARROW));
      }
      if (Golems.shot(golem, target.location().add(0, target.height() * 0.5D, 0), AdaptParticles.ARROW_WAKE.type())) {
        golem.swingHand(Hand.MAIN_HAND);
      } else {
        Vec3 path = target.location().add(0, target.height() * 0.5D, 0).position().subtract(golem.location().add(0, golem.height() * 0.7D, 0).position());
        fx(golem.location().add(0, golem.height() * 0.7D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
            .line(Particles.CRIT, path.x(), path.y(), path.z(), 10);
      }
    }
    return shots > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private @Nullable LivingRef target(PlayerRef owner, MobRef golem, double range) {
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    int seen = 0;
    for (EntityRef near : golem.nearbyEntities(range, range, range)) {
      if (++seen > getConfig().maxScanned) {
        break;
      }
      if (near instanceof LivingRef mob && !(near instanceof PlayerRef) && !mob.isDead() && mob.has(EntityTrait.MONSTER)
          && Golems.of(mob).isEmpty() && canPVE(owner, mob) && golem.hasLineOfSight(mob)) {
        double distance = mob.location().distanceSquared(golem.location());
        if (distance < bestDistance) {
          bestDistance = distance;
          best = mob;
        }
      }
    }
    return best;
  }

  /** Up to {@code count} other hostiles just past the target along the shot. */
  private List<LivingRef> behind(PlayerRef owner, MobRef golem, LivingRef target, int count) {
    List<LivingRef> pierced = new ArrayList<>();
    if (count <= 0) {
      return pierced;
    }
    Vec3 shot = target.location().position().subtract(golem.location().position());
    if (shot.length() < 1.0E-3D) {
      return pierced;
    }
    Vec3 unit = shot.normalize();
    double r = getConfig().pierceReach;
    for (EntityRef near : target.nearbyEntities(r, r, r)) {
      if (pierced.size() >= count) {
        break;
      }
      if (near instanceof LivingRef mob && !(near instanceof PlayerRef) && !mob.isDead() && !mob.uuid().equals(target.uuid())
          && mob.has(EntityTrait.MONSTER) && Golems.of(mob).isEmpty() && canPVE(owner, mob)
          && mob.location().position().subtract(target.location().position()).dot(unit) > 0D) {
        pierced.add(mob);
      }
    }
    return pierced;
  }

  @ConfigDescription("Your Guardian and iron golems shoot arrows from your inventory at hostile mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most golems that shoot in one volley at levels 1, 2 and 3.", impact = "Higher values field more archers.")
    int[] golemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from each golem it shoots at, at levels 1, 2 and 3.", impact = "Higher values let golems shoot farther.")
    double[] rangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Time between two volleys at levels 1, 2 and 3, in milliseconds.", impact = "Lower values shoot more often.")
    long[] shotMillisByLevel = {3_000L, 2_500L, 2_000L};
    @ConfigDoc(value = "Blocks from you within which golems join a volley.", impact = "Higher values let farther golems shoot.")
    double escortRadius = 24D;
    @ConfigDoc(value = "Damage of one golem arrow before Force Shot.", impact = "Higher values make golem arrows hurt more.")
    double arrowDamage = 4D;
    @ConfigDoc(value = "Extra damage share per level of Force Shot you have.", impact = "Higher values make Force Shot count for more.")
    double forceBonusPerLevel = 0.15D;
    @ConfigDoc(value = "Most extra mobs one arrow passes through with Arrow Piercing.", impact = "Higher values let arrows pass through more mobs.")
    int maxPierced = 3;
    @ConfigDoc(value = "Blocks past the target a pierced mob can stand.", impact = "Higher values pierce looser lines.")
    double pierceReach = 3D;
    @ConfigDoc(value = "Chance per level of Arrow Recovery that a spent arrow comes back to you.", impact = "Higher values save more arrows.")
    double recoveryChancePerLevel = 0.15D;
    @ConfigDoc(value = "Most nearby entities a golem looks through for a target.", impact = "Higher values search crowded areas more fully.")
    int maxScanned = 48;
  }
}
