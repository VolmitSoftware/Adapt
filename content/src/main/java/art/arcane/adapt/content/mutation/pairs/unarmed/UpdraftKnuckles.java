package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Unarmed leading Agility, first ability: a bare-hand hit landed in the air holds you up, lifts an airborne mob so it
 * stays in reach, and every few hits gives back a Skyrunner charge. All of it runs on one air budget counted in server
 * ticks from the moment you leave the ground, so refunded Skyrunner jumps spend the same budget.
 */
public final class UpdraftKnuckles extends PairAbility<UpdraftKnuckles.Config> {
  static final Id CUE = UnarmedDeclarations.cue("updraft_knuckles");
  private static final String SLOT = "updraft";
  private static final Id BREEZE_JUMP = Id.minecraft("entity.breeze.jump");
  private static final List<PlatformNeed> NATIVE_GRAVITY = List.of(PlatformNeed.nativeAttribute(Attributes.GRAVITY));

  private final Map<UUID, Airtime> airtimes = playerState();

  public UpdraftKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    requires(Skyrunner.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().liftTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().hitsPerChargeByLevel, level), 2);
    statLore(v, Format.duration((double) byLevel(getConfig().airBudgetMillisByLevel, level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!airborne(player)) {
      if (!airtimes.isEmpty()) {
        land(player);
      }
    } else if (!airtimes.containsKey(player.uuid()) && getActiveLevel(player) > 0) {
      airtimes.put(player.uuid(), new Airtime(AdaptApi.clock().tick()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    land(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    land(e.player());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target.uuid().equals(player.uuid()) || player.uuid().equals(target.tameOwner())
        || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player) || !airborne(player)
        || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public void unregister() {
    airtimes.values().forEach(Airtime::stopClamp);
    airtimes.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    long now = AdaptApi.clock().tick();
    Airtime air = airtimes.computeIfAbsent(player.uuid(), (UUID ignored) -> new Airtime(now));
    long left = air.since + byLevel(getConfig().airBudgetMillisByLevel, level) / 50L - now;
    if (left <= 0L) {
      return Outcome.MISSED;
    }
    hang(player, air, (int) Math.min(left, byLevel(getConfig().liftTicksByLevel, level)), now);
    boolean lifted = lift(air, target, byLevel(getConfig().targetLiftByLevel, level));
    air.hits++;
    if (air.hits % Math.max(1, byLevel(getConfig().hitsPerChargeByLevel, level)) == 0) {
      Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
      if (skyrunner != null) {
        skyrunner.refundCharge(player);
      }
    }
    addStat(player, "unarmed.updraft-knuckles.hangs", 1);
    show(player, target, lifted);
    return Outcome.QUIET;
  }

  /** Stops the fall and cuts gravity for {@code ticks}; without a real gravity attribute the fall is held at zero. */
  private void hang(PlayerRef player, Airtime air, int ticks, long now) {
    Vec3 velocity = player.velocity();
    if (velocity.y() < 0D) {
      player.setVelocity(velocity.withY(0D));
    }
    player.setFallDistance(0F);
    if (PlatformNeed.usable(NATIVE_GRAVITY)) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.GRAVITY, -getConfig().gravityCut,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
      return;
    }
    air.hangUntil = now + ticks;
    if (air.clamp == null || air.clamp.isCancelled()) {
      air.clamp = AdaptApi.scheduler().repeatEntity(player, () -> clamp(player, air), 1L, 1L, () -> air.clamp = null);
    }
  }

  private void clamp(PlayerRef player, Airtime air) {
    if (airtimes.get(player.uuid()) != air || AdaptApi.clock().tick() >= air.hangUntil || !airborne(player)) {
      air.stopClamp();
      return;
    }
    Vec3 velocity = player.velocity();
    if (velocity.y() < 0D) {
      player.setVelocity(velocity.withY(0D));
    }
  }

  /** Lifts an airborne creature that is not a player and not knockback immune, a few times per creature per airtime. */
  private boolean lift(Airtime air, LivingRef target, double lift) {
    if (target instanceof PlayerRef || target.isOnGround() || knockbackImmune(target)) {
      return false;
    }
    int done = air.lifts.getOrDefault(target.uuid(), 0);
    if (done >= getConfig().maxLiftsPerTarget) {
      return false;
    }
    air.lifts.put(target.uuid(), done + 1);
    Vec3 velocity = target.velocity();
    target.setVelocity(velocity.withY(Math.max(velocity.y(), lift)));
    return true;
  }

  private static boolean knockbackImmune(LivingRef target) {
    double resistance = target.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    return !Double.isNaN(resistance) && resistance >= 1D;
  }

  private void show(PlayerRef player, LivingRef target, boolean lifted) {
    Loc feet = player.location();
    Vec3 contact = FxAnchors.contact(target, feet).position();
    Vec3 offset = contact.subtract(feet.position());
    cue(feet, new FxCue(CUE, FxArgs.builder().vector("contact", contact).vector("direction", UnarmedKit.flatLook(player))
            .flag("lifted", lifted).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .ring(Particles.CLOUD, 0.45D, 6, 0.05D)
            .particle(Particles.CRIT, 3, offset.x(), offset.y(), offset.z(), 0.1D, 0.1D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.6F, 1.0F)
            .sound(BREEZE_JUMP, 0.3F, 1.2F));
  }

  /** Ends the airtime: the budget, hit count and lift counts reset and the gravity cut comes off. */
  private void land(PlayerRef player) {
    Airtime air = airtimes.remove(player.uuid());
    if (air != null) {
      air.stopClamp();
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.GRAVITY);
    }
  }

  /** Off the ground on their own: not gliding, flying, swimming or riding. */
  static boolean airborne(PlayerRef player) {
    return !player.isOnGround() && !player.isGliding() && !player.isFlying() && !player.isSwimming()
        && player.vehicle() == null;
  }

  static final class Airtime {
    final long since;
    final Map<UUID, Integer> lifts = new HashMap<>();
    int hits;
    long hangUntil;
    TaskHandle clamp;

    Airtime(long since) {
      this.since = since;
    }

    void stopClamp() {
      TaskHandle task = clamp;
      clamp = null;
      if (task != null) {
        task.cancel();
      }
    }
  }

  @ConfigDescription("Bare-hand hits you land in the air hold you up, lift airborne mobs and give back Skyrunner charges, on one air budget per jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks each airborne hit holds you up at levels 1, 2 and 3.", impact = "Higher values hang longer per hit.")
    int[] liftTicksByLevel = {12, 16, 20};
    @ConfigDoc(value = "Share of gravity taken off while you hang.", impact = "Higher values fall slower while hanging.")
    double gravityCut = 0.7D;
    @ConfigDoc(value = "Upward speed given to an airborne mob you hit at levels 1, 2 and 3.", impact = "Higher values keep mobs higher.")
    double[] targetLiftByLevel = {0.35D, 0.45D, 0.55D};
    @ConfigDoc(value = "Airborne hits per Skyrunner charge given back at levels 1, 2 and 3.", impact = "Lower values refund charges faster.")
    int[] hitsPerChargeByLevel = {2, 2, 1};
    @ConfigDoc(value = "Time off the ground the effects work for at levels 1, 2 and 3, in milliseconds.", impact = "Higher values allow longer air fights.")
    long[] airBudgetMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Most times one mob is lifted per airtime.", impact = "Higher values juggle one mob longer.")
    int maxLiftsPerTarget = 3;
  }
}
