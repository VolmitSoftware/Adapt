package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Unarmed leading Architect, third ability: a creature you send flying into a block someone placed, or into Brick Ring
 * or Backstop glass, takes an impact that grows with its speed and reels, dazed. The block takes nothing.
 */
public final class HardWalls extends PairAbility<HardWalls.Config> {
  static final Id CUE = UnarmedDeclarations.cue("hard_walls");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final int PRUNE_AT = 256;

  /** Creature, then until when a flight already follows it. */
  private final Map<UUID, Long> following = new ConcurrentHashMap<>();
  /** Creature, then when it last took the impact. */
  private final Map<UUID, Long> struck = new ConcurrentHashMap<>();
  private final BiConsumer<PlayerRef, LivingRef> shoves = this::shoved;

  public HardWalls(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(byLevel(c.minByLevel, level), 0) + " to " + Format.f(byLevel(c.maxByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(c.dazeTicksByLevel, level) * 50D, 1), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    UnarmedHolds.watchShove(shoves);
  }

  @Override
  public void unregister() {
    UnarmedHolds.unwatchShove(shoves);
    following.clear();
    struck.clear();
    super.unregister();
  }

  /** A plain sprint punch throws the creature back too, without any of the moves that report a shove. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && !AbilityDamage.dealing() && e.damager() instanceof PlayerRef player
        && e.entity() instanceof LivingRef target && UnarmedKit.sprintPunch(player)) {
      shoved(player, target);
    }
  }

  /** A creature the player just sent flying is followed until it meets a wall, stops, or the follow runs out. */
  private void shoved(PlayerRef player, LivingRef target) {
    if (target.uuid().equals(player.uuid()) || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    int ticks = getConfig().followTicks;
    Long until = following.get(target.uuid());
    if (until != null && until > now) {
      return;
    }
    following.put(target.uuid(), now + (ticks * 50L));
    Flight.follow(target, ticks, (Flight flight) -> {
      BlockRef wall = flight.wall();
      if (wall == null) {
        return false;
      }
      double speed = Math.max(flat(flight.previous()), flat(flight.velocity()));
      if (speed < getConfig().minSpeed) {
        return false;
      }
      following.remove(target.uuid());
      if (built(wall)) {
        fire(player, target, wall.center(), false, new Impact(wall, travel(flight), speed));
      }
      return true;
    });
  }

  /** A block a player placed, whoever it was, or a standing Brick Ring or Backstop block. */
  boolean built(BlockRef block) {
    if (XpProvenance.isPlayerPlaced(block)) {
      return true;
    }
    BrickRing ring = PairAbility.owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.FIRST)), BrickRing.class);
    Backstop backstop = PairAbility.owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.SECOND)), Backstop.class);
    return (ring != null && ring.raised(block)) || (backstop != null && backstop.raised(block));
  }

  @Override
  public Outcome run(BlockUse use) {
    Impact impact = context(Impact.class);
    PlayerRef player = use.player();
    if (impact == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    long now = AdaptApi.clock().millis();
    Long last = struck.get(target.uuid());
    if (last != null && now - last < c.spacingMillis) {
      return Outcome.MISSED;
    }
    prune(now);
    struck.put(target.uuid(), now);
    int level = use.level();
    double damage = Math.max(byLevel(c.minByLevel, level), Math.min(byLevel(c.maxByLevel, level), c.perSpeed * impact.speed()));
    int daze = byLevel(c.dazeTicksByLevel, level);
    if (target instanceof PlayerRef) {
      AbilityDamage.deal(target, damage * c.playerScale, player);
      target.addEffect(EffectInstance.of(SLOWNESS, daze, c.playerSlownessAmplifier));
    } else {
      AbilityDamage.deal(target, damage, player);
      target.addEffect(EffectInstance.of(SLOWNESS, daze, c.slownessAmplifier));
      target.addEffect(EffectInstance.of(WEAKNESS, daze, c.weaknessAmplifier));
    }
    BlockRef wall = impact.wall();
    Loc face = wall.center().add(impact.into().multiply(-0.5D));
    cue(face, new FxCue(CUE, FxArgs.builder().vector("direction", impact.into()).id("block", wall.type())
            .number("speed", impact.speed()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(wall.state()), 10, 0D, 0D, 0D, 0.25D, 0.05D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.9F, 0.6F)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 0.9F));
    return Outcome.QUIET;
  }

  private void prune(long now) {
    if (struck.size() > PRUNE_AT) {
      struck.values().removeIf((Long at) -> now - at >= getConfig().spacingMillis);
    }
    if (following.size() > PRUNE_AT) {
      following.values().removeIf((Long until) -> until <= now);
    }
  }

  private static Vec3 travel(Flight flight) {
    Vec3 before = new Vec3(flight.previous().x(), 0D, flight.previous().z());
    Vec3 into = before.lengthSquared() > 1.0E-6D ? before : new Vec3(flight.velocity().x(), 0D, flight.velocity().z());
    return into.lengthSquared() > 1.0E-6D ? into.normalize() : Vec3.ZERO;
  }

  private static double flat(Vec3 velocity) {
    return Math.hypot(velocity.x(), velocity.z());
  }

  private record Impact(BlockRef wall, Vec3 into, double speed) {
  }

  @ConfigDescription("A creature you knock into a built block or one of your glass walls takes a crushing impact and reels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Impact damage per block per tick of the creature's speed when it hits.", impact = "Higher values reward harder knockback.")
    double perSpeed = 2.5D;
    @ConfigDoc(value = "Least impact damage at levels 1, 2 and 3.", impact = "Higher values make every slam hurt.")
    double[] minByLevel = {5D, 7D, 9D};
    @ConfigDoc(value = "Most impact damage at levels 1, 2 and 3.", impact = "Higher values let the fastest slams hit harder.")
    double[] maxByLevel = {10D, 14D, 18D};
    @ConfigDoc(value = "Ticks the creature stays dazed at levels 1, 2 and 3.", impact = "Higher values hold it reeling longer.")
    int[] dazeTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Slowness amplifier of the daze on mobs; 3 is Slowness IV.", impact = "Higher values slow dazed mobs more.")
    int slownessAmplifier = 3;
    @ConfigDoc(value = "Weakness amplifier of the daze on mobs; 1 is Weakness II.", impact = "Higher values weaken dazed mobs more.")
    int weaknessAmplifier = 1;
    @ConfigDoc(value = "Slowness amplifier of the daze on players; 1 is Slowness II.", impact = "Higher values slow dazed players more.")
    int playerSlownessAmplifier = 1;
    @ConfigDoc(value = "Milliseconds before the same creature can take the impact again.", impact = "Lower values allow faster repeat slams.")
    long spacingMillis = 1_500L;
    @ConfigDoc(value = "Share of the impact damage players take.", impact = "Higher values make slams hurt players more.")
    double playerScale = 0.5D;
    @ConfigDoc(value = "Ticks a creature is followed after you send it flying.", impact = "Higher values catch slams after longer flights.")
    int followTicks = 30;
    @ConfigDoc(value = "Least speed, in blocks per tick, that counts as hitting the wall.", impact = "Higher values ignore softer bumps.")
    double minSpeed = 0.3D;
  }
}
