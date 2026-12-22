package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.taming.PetBites;
import art.arcane.adapt.content.adaptation.taming.PetFlights;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Taming leading Agility, third ability: your Grappling Line carries the pack. Every pet near you is thrown after you
 * on an arc that lands beside where you land, and pounces on the nearest hostile; hooking one of your own pets reels
 * you to it and sends you off with Untouchable's burst.
 */
public final class PackLine extends PairAbility<PackLine.Config> {
  /** Vanilla's per-tick horizontal drag in the air and vertical drag, and gravity, which the arc is solved against. */
  private static final double AIR_DRAG = 0.91D;
  private static final double FALL_DRAG = 0.98D;
  private static final double GRAVITY = 0.08D;
  private static final double TERMINAL = GRAVITY * FALL_DRAG / (1D - FALL_DRAG);
  private static final double GOLDEN_ANGLE = 2.399963229728653D;

  public PackLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(Skyrunner.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().biteBonusByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().maxPets, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    Skyrunner.grappleHook(getId(), new Skyrunner.GrappleHook() {
      @Override
      public boolean hookEntity(PlayerRef p, LivingRef target) {
        return getActiveLevel(p) > 0 && requirementsMet(p) && TamePets.isOwnedPet(target, p.uuid());
      }

      @Override
      public void reelStarted(PlayerRef p, Loc arrival) {
        if (getActiveLevel(p) > 0 && requirementsMet(p)) {
          fire(p, null, arrival, false);
        }
      }
    });
  }

  @Override
  public void unregister() {
    Skyrunner.grappleHook(getId(), null);
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc arrival = use.at();
    if (arrival == null) {
      return Outcome.MISSED;
    }
    LivingRef anchor = anchorPet(player, arrival);
    if (anchor != null) {
      anchored(player, anchor, arrival);
      return Outcome.QUIET;
    }
    List<LivingRef> pets = new ArrayList<>(TamePets.combatPets(player, byLevel(getConfig().radiusByLevel, use.level())));
    pets.sort(Comparator.comparingDouble((LivingRef pet) -> pet.location().distanceSquared(player.location())));
    int count = Math.min(pets.size(), getConfig().maxPets);
    for (int i = 0; i < count; i++) {
      LivingRef pet = pets.get(i);
      Loc landing = landing(arrival, i);
      int level = use.level();
      boolean first = i == 0;
      AdaptApi.scheduler().runEntity(pet, () -> launch(player, pet, landing, level, first));
    }
    return count > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  /** The pet the line hooked: one of the player's own pets with its middle at the anchor point. */
  private @Nullable LivingRef anchorPet(PlayerRef player, Loc arrival) {
    Vec3 at = arrival.position();
    double radius = getConfig().anchorRadius;
    for (EntityRef entity : arrival.world().entitiesIn(new Box(at.x(), at.y(), at.z(), at.x(), at.y(), at.z()).expand(radius + 1D),
        (EntityRef candidate) -> candidate instanceof LivingRef && TamePets.isOwnedPet(candidate, player.uuid()))) {
      LivingRef pet = (LivingRef) entity;
      Vec3 middle = pet.location().add(0D, pet.height() * 0.5D, 0D).position();
      if (middle.subtract(at).lengthSquared() <= radius * radius) {
        return pet;
      }
    }
    return null;
  }

  /** Reeling to a pet: the collar spark now, Untouchable's burst when the player gets there. */
  private void anchored(PlayerRef player, LivingRef pet, Loc arrival) {
    Vec3 from = player.location().add(0D, 1D, 0D).position();
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_PACK_LINE, FxArgs.builder().text("kind", "anchor")
            .vector("target", from).number("height", pet.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 6, 0D, pet.height() * 0.6D, 0D, 0.2D, 0.1D));
    Arrival watch = new Arrival();
    watch.task = AdaptApi.scheduler().repeatEntity(player, () -> {
      watch.ticks++;
      boolean there = player.location().sameWorld(arrival)
          && player.location().position().subtract(arrival.position()).lengthSquared()
          <= getConfig().arriveRadius * getConfig().arriveRadius;
      if (there) {
        Untouchable untouchable = owned(Untouchable.ID, Untouchable.class);
        if (untouchable != null) {
          untouchable.burst(player);
        }
      }
      if ((there || watch.ticks >= getConfig().arriveWatchTicks || !player.isOnline()) && watch.task != null) {
        watch.task.cancel();
      }
    }, 1L, 1L, () -> {
    });
  }

  /** Throws {@code pet} so it lands at {@code landing}, with no fall damage until it does. */
  private void launch(PlayerRef player, LivingRef pet, Loc landing, int level, boolean first) {
    if (!pet.isValid() || pet.isDead() || !pet.location().sameWorld(landing)) {
      return;
    }
    Vec3 launch = launchVelocity(pet.location().position(), landing.position(), getConfig().maxLaunchSpeed);
    TamePets.leap(pet, pet.location().add(launch.x(), launch.y(), launch.z()), launch.length());
    PetFlights.track(pet, player, getConfig().flightTicks, (LivingRef landed) -> landed(player, landed, level));
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_PACK_LINE, FxArgs.builder().text("kind", "launch")
            .vector("direction", launch).vector("target", landing.position()).id("species", pet.type())
            .flag("sound", first).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.CLOUD, 4, 0D, 0.4D, 0D, 0.15D, 0.02D));
  }

  /** A launched pet is down: it pounces on the nearest hostile and its first bite lands harder on mobs. */
  private void landed(PlayerRef player, LivingRef pet, int level) {
    LivingRef prey = nearestHostile(player, pet);
    Vec3 toward = prey == null ? pet.location().direction() : prey.location().position().subtract(pet.location().position());
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_PACK_LINE, FxArgs.builder().text("kind", "land")
            .vector("direction", toward).id("species", pet.type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.SWEEP_ATTACK, 1, 0D, 0.5D, 0D, 0D, 0D)
            .sound(Sounds.ENTITY_WOLF_GROWL, 0.4F, 1F));
    if (prey == null) {
      return;
    }
    if (pet instanceof MobRef mob) {
      mob.setTarget(prey);
    }
    double attack = pet.attributeValue(Attributes.ATTACK_DAMAGE);
    double bonus = (Double.isNaN(attack) || attack <= 0D ? getConfig().fallbackBiteDamage : attack)
        * byLevel(getConfig().biteBonusByLevel, level);
    // PetBites keeps its windows on the wall clock.
    PetBites.markBonus(pet, null, bonus, 0D, System.currentTimeMillis() + getConfig().biteWindowMillis, true);
    TamePets.leap(pet, prey.location().add(0D, prey.height() * 0.5D, 0D), getConfig().pounceStrength);
  }

  private @Nullable LivingRef nearestHostile(PlayerRef player, LivingRef pet) {
    Vec3 at = pet.location().position();
    double radius = getConfig().pounceRadius;
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : pet.location().world().entitiesIn(new Box(at.x(), at.y(), at.z(), at.x(), at.y(), at.z()).expand(radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead() && candidate.has(EntityTrait.ENEMY))) {
      LivingRef hostile = (LivingRef) entity;
      double distance = hostile.location().distanceSquared(pet.location());
      if (distance <= radius * radius && distance < best && hostile.tameOwner() == null
          && !isProtectedFriendly(player, hostile) && canDamageTarget(player, hostile)) {
        best = distance;
        nearest = hostile;
      }
    }
    return nearest;
  }

  /** The point beside {@code arrival} where the pet at {@code index} should come down. */
  private Loc landing(Loc arrival, int index) {
    double radius = Math.min(getConfig().maxSpread, getConfig().firstSpread + (getConfig().spreadStep * index));
    double angle = index * GOLDEN_ANGLE;
    return arrival.add(Math.cos(angle) * radius, 0D, Math.sin(angle) * radius);
  }

  /**
   * The launch velocity, in blocks per tick, that carries a body from {@code from} to {@code to} under vanilla air drag
   * and gravity: the shortest flight time whose launch speed stays within {@code maxSpeed}.
   */
  static Vec3 launchVelocity(Vec3 from, Vec3 to, double maxSpeed) {
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    double dy = to.y() - from.y();
    double flatLength = Math.sqrt((dx * dx) + (dz * dz));
    double range = Math.max(0.5D, flatLength);
    Vec3 flat = flatLength < 1.0E-6D ? Vec3.ZERO : new Vec3(dx / flatLength, 0D, dz / flatLength);
    Vec3 best = Vec3.ZERO;
    for (int ticks = 8; ticks <= 80; ticks++) {
      double horizontal = range * (1D - AIR_DRAG) / (1D - Math.pow(AIR_DRAG, ticks));
      double vertical = (dy + (TERMINAL * ticks)) * (1D - FALL_DRAG) / (1D - Math.pow(FALL_DRAG, ticks)) - TERMINAL;
      best = flat.multiply(horizontal).withY(vertical);
      if (best.length() <= maxSpeed) {
        break;
      }
    }
    return best;
  }

  private static final class Arrival {
    private int ticks;
    private volatile TaskHandle task;
  }

  @ConfigDescription("Grappling carries your pets after you to land beside you and pounce; hooking a pet reels you to it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you pets are thrown after your grapple, in blocks, at levels 1, 2 and 3.", impact = "Higher values call pets from farther away.")
    double[] radiusByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Extra damage of a landed pet's first bite as a share of its attack damage, at levels 1, 2 and 3.", impact = "Higher values make the pounce hit harder.")
    double[] biteBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most pets one grapple carries.", impact = "Higher values carry bigger packs at a small cost.")
    int maxPets = 8;
    @ConfigDoc(value = "How far from a landed pet it looks for something to pounce on, in blocks.", impact = "Higher values pounce on farther targets.")
    double pounceRadius = 8D;
    @ConfigDoc(value = "Strength of the pounce leap at the prey.", impact = "Higher values make the pounce longer.")
    double pounceStrength = 0.9D;
    @ConfigDoc(value = "How long a landed pet's marked bite stays ready, in milliseconds.", impact = "Higher values give the pet longer to land the bite.")
    long biteWindowMillis = 5_000L;
    @ConfigDoc(value = "Attack damage assumed for a pet that reports none.", impact = "Higher values raise the bonus of such pets.")
    double fallbackBiteDamage = 4D;
    @ConfigDoc(value = "Fastest a pet is thrown, in blocks per tick.", impact = "Higher values give flatter, quicker arcs.")
    double maxLaunchSpeed = 2.6D;
    @ConfigDoc(value = "Ticks a flight is watched before the pet counts as landed.", impact = "Higher values wait longer for a pet that stays in the air.")
    int flightTicks = 100;
    @ConfigDoc(value = "Distance from your landing point to the first pet's landing point, in blocks.", impact = "Higher values spread the pack wider.")
    double firstSpread = 0.8D;
    @ConfigDoc(value = "Distance added for each further pet, in blocks.", impact = "Higher values spread the pack wider.")
    double spreadStep = 0.3D;
    @ConfigDoc(value = "Farthest a pet lands from your landing point, in blocks.", impact = "Higher values let the pack scatter further.")
    double maxSpread = 2.5D;
    @ConfigDoc(value = "How close the line's anchor must be to a pet's middle to count as hooking it, in blocks.", impact = "Higher values accept looser hooks.")
    double anchorRadius = 0.75D;
    @ConfigDoc(value = "How close to a hooked pet you must get for Untouchable's burst, in blocks.", impact = "Higher values give the burst sooner.")
    double arriveRadius = 2.5D;
    @ConfigDoc(value = "Ticks the reel to a pet is watched for your arrival.", impact = "Higher values wait longer for a slow reel.")
    int arriveWatchTicks = 60;
  }
}
