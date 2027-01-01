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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.taming.PetBites;
import art.arcane.adapt.content.adaptation.taming.PetFlights;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/**
 * Taming leading Axes, third ability: Worldsplitter's throw while sneaking beside a wolf, cat or fox throws the pet
 * instead of the axe. It lands where you aimed with Worldsplitter's ground smash and goes for the nearest hostile with
 * a hard first bite that shreds.
 */
public final class HurledHound extends PairAbility<HurledHound.Config> {
  private static final Set<Id> THROWABLE = Set.of(Id.minecraft("wolf"), Id.minecraft("cat"), Id.minecraft("fox"));
  private static final Id SPEED = Id.minecraft("speed");

  private final AxeSmash smasher = new AxeSmash(this, (PlayerRef owner, List<LivingRef> hits) ->
      addStat(owner, "taming.hurled-hound.smashed", hits.size()));
  /** The server tick of each player's last throw gesture this ability took, so Worldsplitter skips that click. */
  private final Map<UUID, Long> claimed = playerState();
  /** Landed pets whose next bite on their prey also shreds it. */
  private final Map<UUID, Bite> bites = new ConcurrentHashMap<>();

  public HurledHound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(Worldsplitter.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().smashShareByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    AxeThrow.yieldTo(getId(), this::claimedNow);
  }

  @Override
  public void unregister() {
    AxeThrow.yieldTo(getId(), null);
    bites.clear();
    super.unregister();
  }

  private boolean claimedNow(PlayerRef player) {
    Long tick = claimed.get(player.uuid());
    return tick != null && tick == AdaptApi.platform().host().currentTick();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    PlayerRef player = e.player();
    if (!player.isSneaking() || getActiveLevel(player) <= 0 || !AxesKit.countsAsAxe(player, player.inventory().mainHand())
        || !readyToFire(player)) {
      return;
    }
    LivingRef pet = TamePets.nearest(player, getConfig().petRadius, HurledHound::throwable);
    if (pet == null) {
      return;
    }
    claimed.put(player.uuid(), AdaptApi.platform().host().currentTick());
    fire(player, pet, null, false, e);
  }

  /** A wolf, cat or fox standing free: not riding, not ridden. */
  static boolean throwable(LivingRef pet) {
    return THROWABLE.contains(pet.type()) && pet.vehicle() == null && pet.passengers().isEmpty() && !pet.isDead();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef pet)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Loc landing = aim(player, byLevel(getConfig().rangeByLevel, level));
    if (landing == null || !SafeTeleport.admits(this, player, pet, landing)) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(pet, () -> launch(player, pet, landing, level));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "taming.hurled-hound.throws", 1);
    return Outcome.QUIET;
  }

  /** Where the throw comes down: on the first block the aim meets within range, or at full range over open air. */
  private @Nullable Loc aim(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    BlockHit hit = eye.world().rayTraceBlockHit(eye.position(), look, range, false);
    Vec3 at;
    if (hit == null) {
      at = eye.position().add(look.multiply(range));
    } else if (hit.face() == BlockFace.UP) {
      at = hit.position();
    } else {
      at = hit.position().subtract(look.withY(0D).multiply(getConfig().wallStandOff));
    }
    return at.isFinite() ? new Loc(eye.world(), at.x(), at.y(), at.z()) : null;
  }

  private void launch(PlayerRef player, LivingRef pet, Loc landing, int level) {
    if (!pet.isValid() || pet.isDead() || !pet.location().sameWorld(landing)) {
      return;
    }
    Vec3 velocity = PackLine.launchVelocity(pet.location().position(), landing.position(), getConfig().maxLaunchSpeed);
    pet.setVelocity(velocity);
    pet.setFallDistance(0F);
    PetFlights.track(pet, player, getConfig().flightTicks, (LivingRef landed) -> landed(player, landed, level));
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_HURLED_HOUND, FxArgs.builder().text("kind", "launch")
            .vector("direction", velocity).vector("target", landing.position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.trail(Particles.CLOUD, velocity.x(), velocity.y(), velocity.z(), 1.5D, 4)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.4F, 1.3F));
  }

  /** The pet is down: Worldsplitter's smash goes off under it and it goes for the nearest hostile. */
  private void landed(PlayerRef player, LivingRef pet, int level) {
    Worldsplitter worldsplitter = owned(Worldsplitter.ID, Worldsplitter.class);
    if (worldsplitter == null || !player.isOnline()) {
      return;
    }
    Config config = getConfig();
    int smashLevel = Math.max(1, worldsplitter.getActiveLevel(player));
    double damage = worldsplitter.getSmashDamage(smashLevel) * byLevel(config.smashShareByLevel, level);
    double radius = worldsplitter.getSmashRadius(smashLevel);
    Loc at = pet.location();
    UUID owner = player.uuid();
    AdaptApi.scheduler().runEntity(player, () -> smasher.smash(player, at, radius, damage, damage * config.smashEdgeRatio,
        config.smashForce, worldsplitter.preferenceEnabled(player, AxePreferences.IGNORE_PASSIVE),
        UnaryOperator.identity(), (LivingRef target) -> !TamePets.isOwnedPet(target, owner)));
    pet.addEffect(EffectInstance.of(SPEED, config.speedTicks, config.speedAmplifier));
    LivingRef prey = nearestHostile(player, pet);
    Id ground = at.world().blockAt((int) Math.floor(at.x()), (int) Math.floor(at.y() - 0.01D), (int) Math.floor(at.z())).type();
    cue(at, new FxCue(TamingDeclarations.CUE_HURLED_HOUND, FxArgs.builder().text("kind", "land")
            .number("radius", radius).id("species", pet.type()).id("block", ground).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .ring(Particles.blockCrack(AdaptApi.platform().host().items().blockState(ground)), Math.min(radius, 2.5D), 10, 0.1D)
            .chord(Sounds.ENTITY_GENERIC_EXPLODE, 0.25F, 1.3F, Sounds.ENTITY_WOLF_GROWL, 0.6F, 1F));
    if (prey == null) {
      return;
    }
    if (pet instanceof MobRef mob) {
      mob.setTarget(prey);
    }
    double attack = pet.attributeValue(Attributes.ATTACK_DAMAGE);
    double bonus = (Double.isNaN(attack) || attack <= 0D ? config.fallbackBiteDamage : attack) * config.firstBiteBonus;
    // PetBites keeps its windows on the wall clock.
    long until = System.currentTimeMillis() + config.biteWindowMillis;
    PetBites.markBonus(pet, prey.uuid(), bonus, 0D, until, true);
    bites.put(pet.uuid(), new Bite(owner, prey.uuid(), until));
  }

  /** A landed pet's first bite on its prey adds one Sundering Cleave shred stack. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (bites.isEmpty() || e.isCancelled()) {
      return;
    }
    Bite bite = bites.get(e.damager().uuid());
    if (bite == null) {
      return;
    }
    if (bite.until() <= System.currentTimeMillis()) {
      bites.remove(e.damager().uuid(), bite);
      return;
    }
    if (!(e.entity() instanceof LivingRef victim) || !victim.uuid().equals(bite.prey()) || PetEvents.biter(e) == null
        || !bites.remove(e.damager().uuid(), bite)) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(bite.owner());
    SunderingCleave cleave = owned(SunderingCleave.ID, SunderingCleave.class);
    if (owner != null && cleave != null) {
      cleave.shred(owner, victim, 1);
    }
  }

  private @Nullable LivingRef nearestHostile(PlayerRef player, LivingRef pet) {
    Vec3 at = pet.location().position();
    double radius = getConfig().pounceRadius;
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : pet.location().world().entitiesIn(Box.around(at, radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead() && candidate.has(EntityTrait.ENEMY))) {
      LivingRef hostile = (LivingRef) entity;
      double distance = hostile.location().distanceSquared(pet.location());
      if (distance <= radius * radius && distance < best && hostile.tameOwner() == null
          && !isProtectedFriendly(player, hostile) && TargetRules.harmable(this, player, hostile)) {
        best = distance;
        nearest = hostile;
      }
    }
    return nearest;
  }

  private record Bite(UUID owner, UUID prey, long until) {
  }

  @ConfigDescription("Sneak and throw with an axe beside a wolf, cat or fox to throw the pet instead; it lands with a ground smash and bites hard.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far you can throw the pet, in blocks, at levels 1, 2 and 3.", impact = "Higher values reach farther ledges.")
    double[] rangeByLevel = {24D, 28D, 32D};
    @ConfigDoc(value = "Share of Worldsplitter's smash damage the landing deals, at levels 1, 2 and 3.", impact = "Higher values make the landing hit harder.")
    double[] smashShareByLevel = {0.7D, 0.85D, 1D};
    @ConfigDoc(value = "Share of the smash's centre damage dealt at its edge.", impact = "Higher values flatten the falloff.")
    double smashEdgeRatio = 0.4D;
    @ConfigDoc(value = "Knockback at the centre of the landing smash.", impact = "Higher values throw creatures farther from the spot.")
    double smashForce = 1D;
    @ConfigDoc(value = "Extra damage of the landed pet's first bite as a share of its attack damage.", impact = "Higher values make the follow-up bite hit harder.")
    double firstBiteBonus = 1D;
    @ConfigDoc(value = "Attack damage assumed for a pet that reports none.", impact = "Higher values raise the bonus of such pets.")
    double fallbackBiteDamage = 4D;
    @ConfigDoc(value = "How long the landed pet's first-bite bonus waits for its bite, in milliseconds.", impact = "Higher values give the pet longer to reach its prey.")
    long biteWindowMillis = 5_000L;
    @ConfigDoc(value = "Ticks of Speed the pet gets on landing.", impact = "Higher values keep the pet quick for longer.")
    int speedTicks = 80;
    @ConfigDoc(value = "Speed amplifier the pet gets on landing, 1 for Speed II.", impact = "Higher values make the landed pet faster.")
    int speedAmplifier = 1;
    @ConfigDoc(value = "How close to you a pet must stand to be thrown, in blocks.", impact = "Higher values pick up pets from farther away.")
    double petRadius = 3D;
    @ConfigDoc(value = "Fastest the pet is thrown, in blocks per tick.", impact = "Higher values give flatter, quicker throws.")
    double maxLaunchSpeed = 3.2D;
    @ConfigDoc(value = "Ticks a throw is watched before the pet counts as landed.", impact = "Higher values wait longer for a long arc.")
    int flightTicks = 40;
    @ConfigDoc(value = "How far from a landed pet it looks for a hostile to attack, in blocks.", impact = "Higher values send it after farther creatures.")
    double pounceRadius = 8D;
    @ConfigDoc(value = "How far short of a wall the throw aims, in blocks.", impact = "Higher values land the pet farther from the wall it was aimed at.")
    double wallStandOff = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
