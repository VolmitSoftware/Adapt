package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.ShieldReflect;
import art.arcane.adapt.content.adaptation.stealth.DecoyActor;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Blocking, first ability: with a shield in your inventory your Phantom Decoy carries it. Arrows and
 * tridents that strike it fly back at their shooters for more damage than they came with, melee hits on it are thrown
 * back at their owners, and every blocked hit keeps the decoy standing a little longer.
 */
public final class BulwarkDouble extends PairAbility<BulwarkDouble.Config> {
  static final Id CUE = StealthDeclarations.cue("bulwark_double");
  private static final Set<Id> RETURNED = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"),
      Id.minecraft("trident"));
  private static final Rgb WARD_TINT = new Rgb(143, 166, 192);
  private static final double CHEST = 1.2D;
  private static final double LAUNCH_OUT = 0.8D;

  private final Map<UUID, Returned> returning = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> bonus = new ConcurrentHashMap<>();
  private Subscription decoyKey = Subscription.NONE;

  private record Returned(double factor, long untilMillis) {
  }

  public BulwarkDouble(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reflectByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().counterByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().maxBonusTicksByLevel, level) * 50L, 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = DecoyWatch.onKey(this, this::equip);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    equip(e.player());
  }

  private void equip(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !carriesShield(player)) {
      return;
    }
    EntityRef decoy = StealthKit.decoy(player);
    if (decoy != null) {
      AdaptApi.scheduler().runEntity(decoy, () -> {
        DecoyActor actor = StealthKit.actor(decoy);
        if (actor != null) {
          actor.equipShield();
        }
      });
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit)) {
      return;
    }
    if (hit.damager() instanceof ProjectileRef shot) {
      Returned back = returning.remove(shot.uuid());
      if (back != null && back.untilMillis() > AdaptApi.clock().millis()) {
        hit.setDamage(hit.damage() * back.factor());
        return;
      }
    }
    PlayerRef owner = StealthKit.online(StealthKit.decoyOwner(e.entity()));
    if (owner == null || getActiveLevel(owner) <= 0 || !carriesShield(owner)) {
      return;
    }
    fire(owner, null, e.entity().location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    Outcome outcome = hit.damager() instanceof ProjectileRef arrow ? reflect(owner, hit, arrow, use.level())
        : counter(owner, hit, use.level());
    if (outcome == Outcome.QUIET) {
      extendLife(owner, hit.entity(), use.level());
    }
    return outcome;
  }

  private Outcome reflect(PlayerRef owner, EntityDamageByEntityEvent hit, ProjectileRef arrow, int level) {
    EntityRef decoy = hit.entity();
    if (BlockingMirror.reflected(arrow) || !RETURNED.contains(arrow.type())
        || !(arrow.shooter() instanceof LivingRef shooter) || shooter.isDead() || shooter.uuid().equals(owner.uuid())
        || !canDamageTarget(owner, shooter) || isProtectedFriendly(owner, shooter)) {
      return Outcome.MISSED;
    }
    Loc guard = decoy.location().add(0D, CHEST, 0D);
    Loc eyes = shooter.eyeLocation();
    ProjectileSnapshot snapshot = arrow.snapshot();
    if (snapshot == null || !eyes.sameWorld(guard)) {
      return Outcome.MISSED;
    }
    Vec3 aim = eyes.position().subtract(guard.position());
    if (aim.lengthSquared() < 1.0E-4D) {
      return Outcome.MISSED;
    }
    DecoyActor actor = StealthKit.actor(decoy);
    if (actor == null || !actor.block(eyes)) {
      return Outcome.MISSED;
    }
    Vec3 direction = aim.normalize();
    double speed = Math.max(getConfig().minReturnSpeed, arrow.velocity().length());
    hit.setCancelled(true);
    ProjectileRef launched = ShieldReflect.launchUnowned(arrow, guard.add(direction.multiply(LAUNCH_OUT)),
        direction.multiply(speed));
    if (launched != null) {
      long now = AdaptApi.clock().millis();
      if (returning.size() >= getConfig().maxRemembered) {
        returning.values().removeIf((Returned old) -> old.untilMillis() <= now);
      }
      returning.put(launched.uuid(), new Returned(byLevel(getConfig().reflectByLevel, level),
          now + getConfig().flightMillis));
    }
    show(owner, guard, eyes.position(), true);
    addStat(owner, "stealth.bulwark-double.shots-returned", 1);
    return Outcome.QUIET;
  }

  private Outcome counter(PlayerRef owner, EntityDamageByEntityEvent hit, int level) {
    if (!(hit.damager() instanceof LivingRef attacker) || attacker.isDead() || attacker.uuid().equals(owner.uuid())
        || bypassesShields(attacker) || !canDamageTarget(owner, attacker) || isProtectedFriendly(owner, attacker)) {
      return Outcome.MISSED;
    }
    EntityRef decoy = hit.entity();
    DecoyActor actor = StealthKit.actor(decoy);
    Loc contact = attacker.location().add(0D, attacker.height() * 0.5D, 0D);
    if (actor == null || !actor.block(attacker.location().add(0D, CHEST, 0D))) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    Vec3 away = attacker.location().position().subtract(decoy.location().position()).withY(0D);
    Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(c.knockback);
    StealthCore.quietHit(owner, attacker.uuid(), c.quietTicks);
    AdaptApi.scheduler().runEntity(attacker, () -> {
      AbilityDamage.deal(attacker, hit.damage() * byLevel(c.counterByLevel, level), owner);
      attacker.setVelocity(push.add(0D, c.knockbackLift, 0D));
    });
    show(owner, decoy.location().add(0D, CHEST, 0D), contact.position(), false);
    addStat(owner, "stealth.bulwark-double.hits-countered", 1);
    return Outcome.QUIET;
  }

  /** Each blocked hit adds life to the standing decoy, up to the level's cap for that decoy. */
  private void extendLife(PlayerRef owner, EntityRef decoy, int level) {
    StealthShadowDecoy decoys = StealthKit.decoys();
    Config c = getConfig();
    int used = bonus.getOrDefault(decoy.uuid(), 0);
    int add = Math.min(c.bonusTicksPerBlock, byLevel(c.maxBonusTicksByLevel, level) - used);
    if (decoys == null || add <= 0 || !decoys.extend(owner.uuid(), add)) {
      return;
    }
    if (bonus.size() >= c.maxRemembered) {
      bonus.clear();
    }
    bonus.put(decoy.uuid(), used + add);
  }

  private void show(PlayerRef owner, Loc guard, Vec3 to, boolean shot) {
    cue(guard, new FxCue(CUE, FxArgs.builder().vector("to", to).flag("shot", shot).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
          fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.65F, 1.2F);
          if (shot) {
            fx.particle(Particles.SMOKE, 3, 0D, 0D, 0D, 0.05D, 0.01D);
          }
        });
    StealthFx.pack(this, guard, owner, PackLook.WARD, WARD_TINT, 0.6D, 4, null);
  }

  private static boolean carriesShield(PlayerRef player) {
    for (ItemRef stack : player.inventory().contents()) {
      if (BlockingShields.isShield(stack)) {
        return true;
      }
    }
    return false;
  }

  /** Axes get past a shield as in vanilla, so the decoy does not answer them. */
  private static boolean bypassesShields(LivingRef attacker) {
    ItemRef weapon = attacker.equipment(EquipmentSlot.MAIN_HAND);
    return weapon != null && !weapon.isEmpty() && weapon.type().path().endsWith("_axe");
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    returning.clear();
    bonus.clear();
    super.unregister();
  }

  @ConfigDescription("With a shield in your inventory your decoy sends arrows back, counters melee hits and stands longer with each block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a returned projectile's damage it deals at levels 1, 2 and 3.", impact = "Higher values make returned arrows hit harder.")
    double[] reflectByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Share of a melee hit's damage thrown back at its owner at levels 1, 2 and 3.", impact = "Higher values make the counter hit harder.")
    double[] counterByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Life the decoy gains from each blocked hit, in ticks.", impact = "Higher values keep the decoy standing longer.")
    int bonusTicksPerBlock = 20;
    @ConfigDoc(value = "Most life one decoy can gain at levels 1, 2 and 3, in ticks.", impact = "Higher values let a decoy stand longer under fire.")
    int[] maxBonusTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Horizontal knockback a countered attacker takes.", impact = "Higher values push attackers further from the decoy.")
    double knockback = 0.5D;
    @ConfigDoc(value = "Upward knockback a countered attacker takes.", impact = "Higher values lift attackers off the ground.")
    double knockbackLift = 0.25D;
    @ConfigDoc(value = "Slowest a returned projectile flies, in blocks per tick.", impact = "Higher values make slow arrows come back faster.")
    double minReturnSpeed = 1.6D;
    @ConfigDoc(value = "Ticks a countered hit's damage provokes nothing from the attacker's group.", impact = "Higher values keep the counter quiet longer.")
    int quietTicks = 10;
    @ConfigDoc(value = "How long a returned projectile keeps its damage share, in milliseconds.", impact = "Higher values cover longer flights.")
    long flightMillis = 30_000L;
    @ConfigDoc(value = "Returned projectiles and decoys remembered before old records are dropped.", impact = "Bounds memory.")
    int maxRemembered = 1024;
  }
}
