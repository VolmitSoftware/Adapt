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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.taming.PetBites;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PathSweep;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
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
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Agility, second ability: a Slipstream slide that passes hostile creatures trips them, and every pet
 * nearby leaps at the nearest tripped creature with a harder next bite.
 */
public final class AnkleBiters extends PairAbility<AnkleBiters.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  /** Ticks past the slide's own length the sweep keeps looking, and the dispatch waits. */
  private static final int SLIDE_SLACK_TICKS = 2;

  /** Owner, then tripped creature, then when this ability last tripped it. */
  private final Map<UUID, Map<UUID, Long>> trippedAt = playerState();
  private Subscription slideHook = Subscription.NONE;

  public AnkleBiters(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
    requires(Slipstream.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().tripTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().biteBonusByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().maxTrippedByLevel, level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    slideHook = Slipstream.onSlide(this::slid);
  }

  @Override
  public void unregister() {
    slideHook.cancel();
    trippedAt.clear();
    super.unregister();
  }

  private void slid(PlayerRef player) {
    if (getActiveLevel(player) > 0 && requirementsMet(player)
        && !TamePets.combatPets(player, getConfig().petRadius).isEmpty()) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Slide slide = new Slide(level, new ArrayList<>());
    Slipstream stream = owned(Slipstream.ID, Slipstream.class);
    int ticks = (stream == null ? getConfig().fallbackSlideTicks : stream.getSlideTicks(stream.getActiveLevel(player)))
        + SLIDE_SLACK_TICKS;
    kick(player);
    PathSweep.track(player, getConfig().reach, ticks, (int) byLevel(getConfig().maxTrippedByLevel, level),
        (PlayerRef mover, LivingRef creature) -> trip(mover, creature, slide));
    AdaptApi.scheduler().runEntity(player, () -> dispatch(player, slide), ticks);
    return Outcome.QUIET;
  }

  /** Dust off the ground at the start of the slide. */
  private void kick(PlayerRef player) {
    Vec3 run = player.velocity().withY(0D);
    Vec3 heading = run.lengthSquared() > 1.0E-4D ? run.normalize() : player.location().direction().withY(0D);
    Id ground = player.world().blockAt(player.location().add(0D, -0.2D, 0D)).type();
    cue(player.location(), new FxCue(TamingDeclarations.CUE_ANKLE_BITERS, FxArgs.builder().text("kind", "kick")
            .vector("direction", heading).id("block", ground).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.blockCrack(player.world().blockAt(player.location()
            .add(0D, -0.2D, 0D)).state()), 6, 0D, 0.1D, 0D, 0.3D, 0.05D));
  }

  private boolean trip(PlayerRef player, LivingRef creature, Slide slide) {
    boolean victim = creature instanceof PlayerRef;
    if (creature.isDead() || (!victim && !creature.has(EntityTrait.ENEMY)) || creature.tameOwner() != null
        || isProtectedFriendly(player, creature) || !canDamageTarget(player, creature)) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    Map<UUID, Long> recent = trippedAt.computeIfAbsent(player.uuid(), (UUID owner) -> new ConcurrentHashMap<>());
    recent.values().removeIf((Long at) -> now - at >= getConfig().retripMillis);
    if (recent.putIfAbsent(creature.uuid(), now) != null) {
      return false;
    }
    if (victim) {
      creature.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, 1));
    } else {
      creature.addEffect(EffectInstance.of(SLOWNESS, (int) byLevel(getConfig().tripTicksByLevel, slide.level()), 2));
      creature.setVelocity(creature.velocity().withY(Math.max(creature.velocity().y(), getConfig().knockUp)));
    }
    boolean first = slide.tripped().isEmpty();
    slide.tripped().add(creature);
    Id ground = creature.world().blockAt(creature.location().add(0D, -0.2D, 0D)).type();
    cue(creature.location(), new FxCue(TamingDeclarations.CUE_ANKLE_BITERS, FxArgs.builder().text("kind", "trip")
            .id("block", ground).flag("sound", first).number("height", creature.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.CRIT, 6, 0D, creature.height() * 0.3D, 0D, 0.3D, 0.2D);
          if (first) {
            fallback.sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.5F, 1F);
          }
        });
    return true;
  }

  /** The slide is over: every pet in range leaps at the tripped creature nearest it and is marked for a harder bite. */
  private void dispatch(PlayerRef player, Slide slide) {
    if (slide.tripped().isEmpty() || !player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    List<LivingRef> pets = new ArrayList<>(TamePets.combatPets(player, getConfig().petRadius));
    pets.sort(Comparator.comparingDouble((LivingRef pet) -> pet.location().distanceSquared(player.location())));
    // PetBites keeps its windows on the wall clock.
    long until = System.currentTimeMillis() + getConfig().biteWindowMillis;
    double share = byLevel(getConfig().biteBonusByLevel, slide.level());
    for (LivingRef pet : pets.subList(0, Math.min(pets.size(), getConfig().maxPets))) {
      LivingRef prey = nearestTripped(pet, slide.tripped());
      if (prey == null) {
        continue;
      }
      AdaptApi.scheduler().runEntity(pet, () -> pounce(player, pet, prey, share, until));
    }
  }

  private void pounce(PlayerRef player, LivingRef pet, LivingRef prey, double share, long until) {
    if (!pet.isValid() || pet.isDead() || prey.isDead() || !pet.location().sameWorld(prey.location())) {
      return;
    }
    if (pet instanceof MobRef mob) {
      mob.setTarget(prey);
    }
    double attack = pet.attributeValue(Attributes.ATTACK_DAMAGE);
    double bonus = (Double.isNaN(attack) || attack <= 0D ? getConfig().fallbackBiteDamage : attack) * share;
    PetBites.markBonus(pet, null, bonus, getConfig().playerBiteShare, until, true);
    Loc chest = prey.location().add(0D, prey.height() * 0.5D, 0D);
    TamePets.leap(pet, chest, getConfig().leapStrength);
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_ANKLE_BITERS, FxArgs.builder().text("kind", "pounce")
            .vector("direction", chest.position().subtract(pet.location().position())).id("species", pet.type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.ENTITY_WOLF_GROWL, 0.4F, 1F));
  }

  private static @Nullable LivingRef nearestTripped(LivingRef pet, List<LivingRef> tripped) {
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (LivingRef creature : tripped) {
      if (creature.isDead() || !creature.location().sameWorld(pet.location())) {
        continue;
      }
      double distance = creature.location().distanceSquared(pet.location());
      if (distance < best) {
        best = distance;
        nearest = creature;
      }
    }
    return nearest;
  }

  private record Slide(int level, List<LivingRef> tripped) {
  }

  @ConfigDescription("Sliding past hostile creatures trips them; your pets leap at them and bite harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a tripped mob is slowed, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep mobs down longer.")
    int[] tripTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Extra damage of a pet's next bite as a share of its attack damage, at levels 1, 2 and 3.", impact = "Higher values make the pounce hit harder.")
    double[] biteBonusByLevel = {0.6D, 0.9D, 1.2D};
    @ConfigDoc(value = "Most creatures one slide trips, at levels 1, 2 and 3.", impact = "Higher values trip more of a crowd.")
    int[] maxTrippedByLevel = {4, 6, 8};
    @ConfigDoc(value = "Upward velocity a tripped mob is thrown with.", impact = "Higher values knock mobs higher.")
    double knockUp = 0.35D;
    @ConfigDoc(value = "Slowness a tripped player gets, in ticks. Players are never thrown up.", impact = "Higher values hold tripped players longer.")
    int playerSlowTicks = 10;
    @ConfigDoc(value = "Time before the same creature can be tripped again, in milliseconds.", impact = "Lower values let one mob be tripped more often.")
    long retripMillis = 4_000L;
    @ConfigDoc(value = "How close a creature must be to the slide's path to be tripped, in blocks.", impact = "Higher values trip wider.")
    double reach = 2D;
    @ConfigDoc(value = "Radius around you in which pets join the pounce, in blocks.", impact = "Higher values call pets from farther away.")
    double petRadius = 16D;
    @ConfigDoc(value = "Most pets that pounce after one slide.", impact = "Higher values send bigger packs at a small cost.")
    int maxPets = 12;
    @ConfigDoc(value = "How long a pet's marked bite stays ready, in milliseconds.", impact = "Higher values give the pet longer to land the bite.")
    long biteWindowMillis = 3_000L;
    @ConfigDoc(value = "Share of the bite bonus a bitten player takes.", impact = "Higher values make the pounce hit players harder.")
    double playerBiteShare = 0.5D;
    @ConfigDoc(value = "Attack damage assumed for a pet that reports none.", impact = "Higher values raise the bonus of such pets.")
    double fallbackBiteDamage = 4D;
    @ConfigDoc(value = "Strength of a pet's leap at its prey.", impact = "Higher values make the leap longer.")
    double leapStrength = 1D;
    @ConfigDoc(value = "Ticks the sweep follows when Slipstream's slide length is unknown.", impact = "Higher values trip further along the slide.")
    int fallbackSlideTicks = 30;
  }
}
