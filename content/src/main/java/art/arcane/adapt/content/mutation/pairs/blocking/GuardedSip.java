package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blocking leading Brewing, first ability: a potion drunk with a shield in the off hand goes down in a fraction of the
 * time and the shield keeps blocking hits from the front while you drink. Splash and lingering potions that hit your
 * raised shield go back to whoever threw them when harmful, or are taken in at full length when helpful.
 */
public final class GuardedSip extends PairAbility<GuardedSip.Config> {
  private static final Id DRINK = Id.minecraft("entity.generic.drink");
  private static final Id BOTTLE_FILL = Id.minecraft("item.bottle.fill");
  private static final Set<Id> THROWN = Set.of(Potions.Type.SPLASH.material(), Potions.Type.LINGERING.material());
  private static final Set<DamageCause> GUARDED = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  private static final DataKey<String> RETURNED_BY = DataKey.adapt("guarded-sip-returned-by", DataCodecs.STRING);
  private final Map<UUID, Long> sips = playerState();

  public GuardedSip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(drinkTicks(level) * 50L, 1), 1);
  }

  /** Ticks a drink takes at {@code level}: the level's share of vanilla's drink, at least one. */
  int drinkTicks(int level) {
    return Math.max(1, (int) Math.round(getConfig().vanillaDrinkTicks * byLevel(getConfig().drinkShareByLevel, level)));
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    ItemRef item = e.item();
    PlayerRef p = e.player();
    if (!e.startsItemUse() || e.hand() != Hand.MAIN_HAND || item == null
        || !Potions.Type.REGULAR.material().equals(item.type()) || getActiveLevel(p) <= 0
        || !BlockingShields.isShield(p.inventory().offHand())) {
      return;
    }
    fire(p, null, p.location(), false, item);
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemRef potion = context(ItemRef.class);
    PlayerRef p = use.player();
    if (potion == null) {
      return Outcome.MISSED;
    }
    int ticks = drinkTicks(use.level());
    sips.put(p.uuid(), AdaptApi.clock().millis());
    if (!UseTimePort.current().setUseRemaining(p, ticks)) {
      // Paper sets the active item after the click, so the first try can come a tick early.
      AdaptApi.scheduler().runEntity(p, () -> UseTimePort.current().setUseRemaining(p, Math.max(1, ticks - 1)), 1L);
    }
    Rgb color = BrewFx.color(potion);
    Vec3 rim = rimOffset(p);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_GUARDED_SIP, FxArgs.builder().color("potion", color)
            .integer("ticks", ticks).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(color, 0.6F), 6, rim.x(), rim.y(), rim.z(), 0.25D, 0.01D)
            .sound(DRINK, 0.6F, 1.5F));
    return Outcome.QUIET;
  }

  /** Whether the player is in a sip this ability sped up, with the potion still at the mouth. */
  boolean sipping(PlayerRef p) {
    Long started = sips.get(p.uuid());
    if (started == null) {
      return false;
    }
    if (AdaptApi.clock().millis() - started > getConfig().vanillaDrinkTicks * 50L + getConfig().graceMillis) {
      sips.remove(p.uuid(), started);
      return false;
    }
    ItemRef active = p.activeItem();
    return active != null && Potions.Type.REGULAR.material().equals(active.type());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !GUARDED.contains(e.cause()) || p.isBlocking()
        || !sipping(p) || getActiveLevel(p) <= 0) {
      return;
    }
    ItemRef shield = p.inventory().offHand();
    if (!BlockingShields.isShield(shield) || p.hasCooldown(BlockingShields.SHIELD) || p.hasCooldown(shield.type())
        || shield.maxDamage() - shield.damage() <= 1 || !BlockingShields.inFront(p, e.damager())) {
      return;
    }
    if (e.damager() instanceof LivingRef attacker && ItemKinds.isAxe(attacker.equipment(EquipmentSlot.MAIN_HAND))) {
      p.setCooldown(shield.type(), getConfig().axeDisableTicks);
      return;
    }
    e.setCancelled(true);
    ShieldAbility.Guard.blockedFromArc(this, p, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef potion = e.projectile();
    if (!THROWN.contains(potion.type()) || !potion.isValid() || !(e.hitEntity() instanceof PlayerRef p)) {
      return;
    }
    if (potion.data().hasAny(RETURNED_BY.id())) {
      // A potion goes back once; the shield that sent it lets it pass while it still overlaps its holder.
      if (p.uuid().toString().equals(potion.data().getOrDefault(RETURNED_BY, ""))) {
        e.setCancelled(true);
      }
      return;
    }
    if (!p.isBlocking() || !BlockingShields.held(this, p) || !BlockingShields.inFront(p, potion)
        || getActiveLevel(p) <= 0) {
      return;
    }
    List<EffectInstance> effects = Brews.effects(potion.item());
    if (effects.isEmpty()) {
      return;
    }
    if (Brews.anyHarmful(effects)) {
      if (AntidoteRim.catching(p)) {
        return;
      }
      sendBack(p, potion);
    } else {
      Brews.apply(p, effects, potion.shooter());
      ItemRef bottle = potion.item();
      if (bottle != null && !bottle.isEmpty()) {
        GuardFx.flyIn(bottle, potion.location(), p);
      }
      potion.remove();
      caught(p, BrewFx.color(effects), BOTTLE_FILL);
    }
    e.setCancelled(true);
  }

  /** Turns the potion back toward its thrower, still thrown by them; straight back off the shield without one. */
  private void sendBack(PlayerRef p, ProjectileRef potion) {
    Vec3 incoming = potion.velocity();
    double speed = Math.max(getConfig().returnSpeed, incoming.length());
    EntityRef thrower = potion.shooter();
    Vec3 aim;
    if (thrower instanceof LivingRef living && living.isValid() && living.world().equals(p.world())) {
      Vec3 to = living.location().position().add(0D, living.height() * 0.6D, 0D).subtract(potion.location().position());
      double flight = to.length() / speed;
      aim = to.normalize().multiply(speed).add(0D, getConfig().gravity * flight * 0.5D, 0D);
    } else {
      aim = incoming.lengthSquared() < 1.0E-6D ? p.location().direction().multiply(speed) : incoming.multiply(-1D);
    }
    potion.data().set(RETURNED_BY, p.uuid().toString());
    potion.setVelocity(aim);
    caught(p, BrewFx.color(potion.item()), Id.minecraft("item.shield.block"));
  }

  private void caught(PlayerRef p, Rgb color, Id sound) {
    Vec3 rim = rimOffset(p);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_GUARDED_SIP, FxArgs.builder().color("potion", color)
            .integer("ticks", getConfig().catchCueTicks).flag("caught", true).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.dust(color, 0.7F), 5, rim.x(), rim.y(), rim.z(), 0.2D, 0.02D)
            .sound(sound, 0.7F, 1.1F));
  }

  /** The off-hand shield face, from the player's feet, where a plain viewer sees the rim. */
  static Vec3 rimOffset(PlayerRef p) {
    return FxAnchors.shield(p, Hand.OFF_HAND).position().subtract(p.location().position());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    sips.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    if (Potions.Type.REGULAR.material().equals(e.item().type())) {
      sips.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    sips.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    sips.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    sips.remove(e.player().uuid());
  }

  @ConfigDescription("Drink potions fast behind your shield, which keeps blocking from the front, and send thrown potions back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks vanilla takes to drink a potion.", impact = "Match the server's drink time; the share below applies to it.")
    int vanillaDrinkTicks = 32;
    @ConfigDoc(value = "Share of the vanilla drink time a drink takes at levels 1, 2 and 3.", impact = "Lower values finish drinks sooner.")
    double[] drinkShareByLevel = {0.5D, 0.35D, 0.2D};
    @ConfigDoc(value = "Milliseconds past the vanilla drink time a drink still counts as guarded, for lag.", impact = "Higher values tolerate more lag.")
    long graceMillis = 500L;
    @ConfigDoc(value = "Ticks an axe hit takes the shield and the drink guard out, as vanilla disables a shield.", impact = "Higher values punish axe hits longer.")
    int axeDisableTicks = 100;
    @ConfigDoc(value = "Least speed of a potion sent back, in blocks per tick.", impact = "Higher values send potions back faster.")
    double returnSpeed = 0.6D;
    @ConfigDoc(value = "Gravity of a thrown potion, in blocks per tick squared, used to arc a returned potion onto its thrower.", impact = "Match the server's potion gravity.")
    double gravity = 0.05D;
    @ConfigDoc(value = "Ticks the catch shows on the shield rim.", impact = "Higher values keep the catch visible longer.")
    int catchCueTicks = 8;
  }
}
