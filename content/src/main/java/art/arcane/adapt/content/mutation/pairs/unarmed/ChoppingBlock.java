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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Axes, third ability: a creature Seismic Throw hurls splits the ground where it lands. A crack runs on
 * along the throw; everything standing on it is cut, thrown up and fully shredded, and the thrown creature is fully
 * shredded without the cut. Your punches hit a creature you fully shredded this way harder while it stays bare.
 */
public final class ChoppingBlock extends HurlAbility<ChoppingBlock.Config> {
  static final Id CUE = UnarmedDeclarations.cue("chopping_block");
  private static final double MOVING_SQUARED = 1.0E-4D;
  private static final int PRUNE_AT = 256;

  /** Creature, then who fully shredded it and the tick that ends. */
  private final Map<UUID, Bare> bare = new ConcurrentHashMap<>();
  /** Thrown creature, then the tick its landing watch runs out; one throw is told by both the hit and the grab. */
  private final Map<UUID, Long> following = new ConcurrentHashMap<>();

  public ChoppingBlock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    bare.clear();
    following.clear();
    super.unregister();
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().tick();
    Long until = following.get(target.uuid());
    if (until != null && until >= now) {
      return;
    }
    following.put(target.uuid(), now + getConfig().maxFlightTicks);
    Vec3 aim = UnarmedKit.flatLook(player);
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (!flight.landed()) {
        return false;
      }
      following.remove(target.uuid());
      fire(player, target, target.location(), false, new Landing(target, direction(flight, aim)));
      return true;
    });
  }

  /** The throw's flat heading: its last travel before landing, else where the player looked when throwing. */
  private static Vec3 direction(Flight flight, Vec3 aim) {
    for (Vec3 travel : List.of(flight.previous(), flight.velocity())) {
      Vec3 flat = new Vec3(travel.x(), 0D, travel.z());
      if (flat.lengthSquared() > MOVING_SQUARED) {
        return flat.normalize();
      }
    }
    return aim;
  }

  /** Bare-hand hits on a creature this player fully shredded hit harder while it still carries the full shred. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void onPunch(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player)) {
      return;
    }
    Bare mark = bare.get(target.uuid());
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (mark == null || !mark.attacker().equals(player.uuid()) || AdaptApi.clock().tick() > mark.until()
        || cleave == null || cleave.stacks(player, target) < mark.stacks()) {
      return;
    }
    e.setDamage(e.damage() * (1D + getConfig().fullShredBonus));
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    PlayerRef player = use.player();
    if (landing == null || landing.direction().lengthSquared() < MOVING_SQUARED) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    LivingRef thrown = landing.thrown();
    Loc start = thrown.location();
    double length = byLevel(c.lengthByLevel, level);
    double damage = byLevel(c.damageByLevel, level) * splitterMultiplier(player);
    long shredTicks = Math.max(1L, c.fullShredMillis / 50L);
    prune();
    shred(player, thrown, shredTicks);
    for (LivingRef struck : onCrack(player, thrown, start, landing.direction(), length)) {
      AbilityDamage.deal(struck, damage, player);
      Vec3 velocity = struck.velocity();
      struck.setVelocity(velocity.withY(Math.max(velocity.y(), c.lift)));
      shred(player, struck, shredTicks);
    }
    show(player, start, landing.direction(), length);
    return Outcome.QUIET;
  }

  /** Creatures standing on the crack: within half its width of the line, on the ground, not the thrown one. */
  List<LivingRef> onCrack(PlayerRef player, LivingRef thrown, Loc start, Vec3 direction, double length) {
    Config c = getConfig();
    double half = c.width / 2D;
    Loc middle = start.add(direction.multiply(length / 2D));
    List<LivingRef> found = new ArrayList<>();
    for (LivingRef living : UnarmedKit.foes(this, player, middle, (length / 2D) + c.width, UnarmedKit.MAX_CREATURES)) {
      if (living.uuid().equals(thrown.uuid()) || !living.isOnGround()) {
        continue;
      }
      Vec3 offset = living.location().position().subtract(start.position());
      double along = (offset.x() * direction.x()) + (offset.z() * direction.z());
      double across = Math.abs((offset.x() * direction.z()) - (offset.z() * direction.x()));
      if (along >= 0D && along <= length && across <= half + (living.width() / 2D)
          && Math.abs(offset.y()) <= c.heightReach) {
        found.add(living);
      }
    }
    return found;
  }

  /** Sundering Cleave's full shred on a creature for the duration, two stacks on a player. */
  private void shred(PlayerRef player, LivingRef target, long ticks) {
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave == null) {
      return;
    }
    if (target instanceof PlayerRef) {
      cleave.applyStacks(player, target, getConfig().playerStacks, ticks);
      return;
    }
    if (cleave.applyStacks(player, target, Integer.MAX_VALUE, ticks)) {
      bare.put(target.uuid(), new Bare(player.uuid(), AdaptApi.clock().tick() + ticks, cleave.stacks(player, target)));
    }
  }

  /** Worldsplitter's throw multiplier when the player holds it, else 1. */
  private static double splitterMultiplier(PlayerRef player) {
    Worldsplitter splitter = PairAbility.owned(Worldsplitter.ID, Worldsplitter.class);
    int level = AxesKit.level(player, Worldsplitter.ID);
    return splitter == null || level <= 0 ? 1D : Math.max(1D, splitter.getDamageMultiplier(level));
  }

  private void prune() {
    if (bare.size() > PRUNE_AT) {
      long now = AdaptApi.clock().tick();
      bare.values().removeIf((Bare mark) -> mark.until() < now);
    }
    if (following.size() > PRUNE_AT) {
      long now = AdaptApi.clock().tick();
      following.values().removeIf((Long until) -> until < now);
    }
  }

  /** Block-crack chips of the ground run along the line with a wood-chop accent; a quiet thud and an axe scrape. */
  private void show(PlayerRef player, Loc start, Vec3 direction, double length) {
    BlockRef ground = start.world().blockAt(start).relative(BlockFace.DOWN);
    BlockRef floor = ground.isSolid() ? ground : start.world().blockAt(start);
    cue(start, new FxCue(CUE, FxArgs.builder().vector("direction", direction).number("length", length)
            .number("width", getConfig().width).id("block", floor.type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .trail(Particles.blockCrack(floor.state()), direction.x(), 0D, direction.z(), length, (int) Math.ceil(length * 2D))
            .trail(Particles.dust(SkillMaterial.AXES_BARK, 0.8F), direction.x(), 0.05D, direction.z(), length,
                (int) Math.ceil(length))
            .chord(Sounds.ENTITY_GENERIC_EXPLODE, 0.3F, 1.4F, Id.minecraft("item.axe.scrape"), 0.8F, 0.8F));
  }

  /** A thrown creature that landed, and the flat heading of its throw. */
  private record Landing(LivingRef thrown, Vec3 direction) {
  }

  /** Who fully shredded a creature, until which tick, and the stack count that is full for them. */
  private record Bare(UUID attacker, long until, int stacks) {
  }

  @ConfigDescription("A creature you throw splits the ground where it lands; everything on the crack is cut, lifted and fully shredded.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the crack runs on from the landing at levels 1, 2 and 3.", impact = "Higher values reach farther down a line.")
    double[] lengthByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Width of the crack in blocks.", impact = "Higher values catch creatures farther to the side.")
    double width = 1.5D;
    @ConfigDoc(value = "Damage to each creature on the crack at levels 1, 2 and 3, before Worldsplitter's multiplier.", impact = "Higher values cut harder.")
    double[] damageByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Upward speed given to creatures on the crack, in blocks per tick.", impact = "Higher values throw them higher.")
    double lift = 0.6D;
    @ConfigDoc(value = "Milliseconds the full shred lasts.", impact = "Higher values keep the line bare longer.")
    long fullShredMillis = 6_000L;
    @ConfigDoc(value = "Extra share of damage your bare-hand hits deal to a creature you fully shredded.", impact = "Higher values make the follow-up punches hit harder.")
    double fullShredBonus = 0.15D;
    @ConfigDoc(value = "Shred stacks a player on the crack takes instead of the full shred.", impact = "Higher values strip players harder.")
    int playerStacks = 2;
    @ConfigDoc(value = "Most blocks above or below the landing a creature may stand and still be on the crack.", impact = "Higher values reach up and down slopes.")
    double heightReach = 1.5D;
    @ConfigDoc(value = "Longest a thrown creature is watched for its landing, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 60;
  }
}
