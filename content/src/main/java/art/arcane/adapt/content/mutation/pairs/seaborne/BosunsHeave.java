package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Seaborne leading Golemancy, third ability: sneak and right-click one of your bound iron golems with a trident and,
 * after a short wind-up, it hurls you along your look in the Riptide spin, wet or dry. Where you land, or at the first
 * creature you hit, the creatures around you take your trident's melee damage and are knocked back. The throw is a
 * velocity, never a teleport, and guards you from its fall.
 */
public final class BosunsHeave extends PairAbility<BosunsHeave.Config> {
  private static final int RING_TICKS = 10;
  private static final double MAX_UP_RADIANS = Math.toRadians(60D);

  private final Map<UUID, Long> flights = playerState();

  public BosunsHeave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().wetFactor - 1D, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking() || !SeaborneKit.TRIDENT.equals(player.inventory().mainHand().type())
        || !(e.clicked() instanceof MobRef body) || getActiveLevel(player) <= 0 || !free(player)) {
      return;
    }
    GolemHandle golem = GolemancyRuntime.handle(body).filter((GolemHandle bound) -> player.uuid().equals(bound.owner())
        && bound.body() == GolemBody.IRON).orElse(null);
    if (golem != null && fire(player, body, body.location(), false, golem)) {
      e.setCancelled(true);
    }
  }

  /** Whether the player may be thrown now: not gliding, riding or already in a throw. */
  private boolean free(PlayerRef player) {
    Long until = flights.get(player.uuid());
    return !player.isGliding() && player.vehicle() == null && (until == null || until <= System.currentTimeMillis());
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    MobRef body = golem == null ? null : golem.entity();
    if (body == null || !body.isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    flights.put(player.uuid(), System.currentTimeMillis() + getConfig().windupTicks * 50L + getConfig().guardMillis);
    body.swingHand(Hand.MAIN_HAND);
    cue(body, phase(0, body, player, null), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 0.8F));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    AdaptApi.scheduler().runEntity(player, () -> hurl(player, body, level), getConfig().windupTicks);
    return Outcome.QUIET;
  }

  private FxCue phase(int phase, MobRef body, PlayerRef player, @Nullable Id block) {
    FxArgs.Builder args = FxArgs.builder().integer("phase", phase).number("height", body.height())
        .vector("to", player.location().position().add(0D, player.height() * 0.5D, 0D));
    if (block != null) {
      args.id("block", block);
    }
    return new FxCue(SeaborneDeclarations.Cues.BOSUNS_HEAVE, args.build());
  }

  /** The wind-up is over: throws the player along their look if they and the golem are still as they were. */
  private void hurl(PlayerRef player, MobRef body, int level) {
    if (!player.isOnline() || player.isDead() || !body.isValid() || body.isDead() || player.isGliding() || player.vehicle() != null
        || getActiveLevel(player) <= 0) {
      flights.remove(player.uuid());
      return;
    }
    Config config = getConfig();
    double distance = byLevel(config.distanceByLevel, level) * (SeaborneKit.wet(player) ? config.wetFactor : 1D);
    Vec3 heading = heading(player);
    FallGuard.arm(player, this, config.guardMillis, false);
    double speed = distance * (1D - config.airDrag);
    Vec3 velocity = heading.multiply(speed);
    player.setVelocity(player.isOnGround() ? velocity.withY(Math.max(velocity.y(), config.groundLift)) : velocity);
    player.startRiptide(config.spinTicks, 0F, player.inventory().mainHand());
    cue(body, phase(1, body, player, null), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.9F, 1F)
            .particle(Particles.SPLASH, 8, 0D, body.height() * 0.5D, 0D, 0.5D, 0.1D));
    SeaborneKit.followJet(player, config.maxFlightTicks, (int tick) -> {
      boolean last = tick >= config.maxFlightTicks;
      LivingRef struck = tick >= config.minFlightTicks ? contact(player) : null;
      if (struck == null && !last && !(tick >= config.minFlightTicks && player.isOnGround())) {
        return true;
      }
      land(player, level);
      return false;
    });
  }

  /** The look of the player, no more than 60 degrees upward; straight up throws along their facing instead. */
  private static Vec3 heading(PlayerRef player) {
    Vec3 look = player.location().direction().normalize();
    double flat = Math.hypot(look.x(), look.z());
    Vec3 around = flat > 1.0E-4D ? new Vec3(look.x() / flat, 0D, look.z() / flat)
        : Vec3.fromRotation(player.location().yaw(), 0F).withY(0D).normalize();
    double rise = Math.min(Math.atan2(look.y(), flat), MAX_UP_RADIANS);
    return new Vec3(around.x() * Math.cos(rise), Math.sin(rise), around.z() * Math.cos(rise));
  }

  /** The nearest creature the flight has run into that the player may hurt, or null. */
  private @Nullable LivingRef contact(PlayerRef player) {
    for (LivingRef creature : SeaborneKit.around(player, player.location().add(0D, player.height() * 0.5D, 0D),
        getConfig().contactReach)) {
      if (strikes(player, creature)) {
        return creature;
      }
    }
    return null;
  }

  private boolean strikes(PlayerRef player, LivingRef creature) {
    boolean hostile = creature instanceof PlayerRef || creature.has(EntityTrait.MONSTER) || creature.has(EntityTrait.ENEMY);
    return hostile && !creature.isDead() && TargetRules.harmable(this, player, creature)
        && (creature instanceof PlayerRef || !TargetRules.claimed(creature));
  }

  /** The ring: the trident's melee damage and a knockback on every hostile mob and damageable player around the player. */
  private void land(PlayerRef player, int level) {
    flights.remove(player.uuid());
    Config config = getConfig();
    Loc at = player.location();
    double trident = player.hasAttribute(Attributes.ATTACK_DAMAGE) ? player.attributeValue(Attributes.ATTACK_DAMAGE) : 1D;
    double damage = Math.max(1D, trident) * byLevel(config.damageShareByLevel, level);
    int hurt = 0;
    for (LivingRef creature : SeaborneKit.around(player, at, config.ringRadius)) {
      if (!strikes(player, creature)) {
        continue;
      }
      boolean other = creature instanceof PlayerRef;
      if (other && ((PlayerRef) creature).isBlocking()) {
        continue;
      }
      double dealt = other ? damage * config.playerShare : damage;
      AdaptApi.scheduler().runEntity(creature, () -> AbilityDamage.deal(creature, dealt, player));
      Vec3 away = creature.location().position().subtract(at.position()).withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO
          : away.normalize().multiply(other ? config.playerKnockback : config.knockback);
      creature.setVelocity(creature.velocity().add(push).withY(config.knockbackLift));
      hurt++;
    }
    addStat(player, "seaborne.bosuns_heave.throws", 1);
    addStat(player, "seaborne.bosuns_heave.hits", hurt);
    Id ground = at.world().blockAt(at.add(0D, -0.5D, 0D)).type();
    cue(at, new FxCue(SeaborneDeclarations.Cues.BOSUNS_HEAVE, FxArgs.builder().integer("phase", 2)
            .number("radius", config.ringRadius).id("block", ground).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.ring(Particles.SPLASH, config.ringRadius * 0.7D, 14, 0.1D)
              .particle(Particles.dust(SkillMaterial.GOLEMANCY_COPPER, 0.8F), 4, 0D, 0.2D, 0D, 0.4D, 0D)
              .sound(Sounds.ITEM_TRIDENT_HIT, 0.9F, 0.8F);
          PackScene ring = PackScene.open(this, at.add(0D, 0.05D, 0D), 48D, RING_TICKS + 4, FxKind.AESTHETIC, player, 0.3D);
          if (ring != null) {
            double span = config.ringRadius * 2D;
            ring.part(PackLook.SHOCK_RING, SkillMaterial.GOLEMANCY_COPPER, Vec3.ZERO, new Vec3(span, 0.05D, span), Quat.IDENTITY, 0D);
            ring.start(3, RING_TICKS);
            ring.later(RING_TICKS - 3, () -> ring.end(5, 1.4D));
          }
        });
  }

  @ConfigDescription("Sneak and right-click your iron golem with a trident and it hurls you in a Riptide spin that crashes into what you land on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Distance in blocks the throw carries you along your look at levels 1, 2 and 3.", impact = "Higher values throw you farther.")
    double[] distanceByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Multiplier on the throw's distance while you are wet or in rain.", impact = "Higher values throw wet players farther.")
    double wetFactor = 1.25D;
    @ConfigDoc(value = "Share of your trident's melee damage the landing ring deals at levels 1, 2 and 3.", impact = "Higher values make the landing hit harder.")
    double[] damageShareByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Radius of the landing ring in blocks.", impact = "Higher values hit more creatures around the landing.")
    double ringRadius = 2.5D;
    @ConfigDoc(value = "Share of the ring's damage a player takes.", impact = "Higher values hurt players in the ring more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Horizontal speed the ring gives mobs, in blocks per tick; 0.4 is about 2 blocks.", impact = "Higher values knock mobs back farther.")
    double knockback = 0.4D;
    @ConfigDoc(value = "Horizontal speed the ring gives players, in blocks per tick; 0.2 is about 1 block.", impact = "Higher values knock players back farther.")
    double playerKnockback = 0.2D;
    @ConfigDoc(value = "Upward speed the ring gives everything it hits, in blocks per tick.", impact = "Higher values lift them higher.")
    double knockbackLift = 0.25D;
    @ConfigDoc(value = "Ticks between the golem's swing and the throw.", impact = "Higher values give a longer, easier to read wind-up.")
    int windupTicks = 8;
    @ConfigDoc(value = "Horizontal drag per tick the throw's speed is sized against; 0.91 is the air's.", impact = "Higher values make the same distance need a gentler throw.")
    double airDrag = 0.91D;
    @ConfigDoc(value = "Upward speed in blocks per tick a throw from the ground gets at least, as Riptide pops you off the floor.", impact = "Higher values lift ground throws higher.")
    double groundLift = 0.4D;
    @ConfigDoc(value = "Ticks the Riptide spin pose lasts where the platform draws it.", impact = "Higher values keep you spinning longer.")
    int spinTicks = 20;
    @ConfigDoc(value = "Ticks after the throw before touching ground or a creature counts as the landing.", impact = "Higher values ignore the launch's first moments longer.")
    int minFlightTicks = 3;
    @ConfigDoc(value = "Most ticks a throw lasts before it lands wherever you are.", impact = "Higher values allow longer arcs.")
    int maxFlightTicks = 80;
    @ConfigDoc(value = "How close in blocks the flight must pass a creature for it to count as a landing.", impact = "Higher values land on creatures farther from your path.")
    double contactReach = 1.2D;
    @ConfigDoc(value = "How long the fall guard lasts at most, in milliseconds.", impact = "Higher values protect longer throws.")
    long guardMillis = 4_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 6_000L};
    }
  }
}
