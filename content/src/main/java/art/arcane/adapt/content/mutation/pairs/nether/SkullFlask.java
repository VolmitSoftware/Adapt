package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Nether leading Brewing, second ability: sneak-right-click with a splash or lingering potion in the main hand and it
 * flies as a Wither King skull. The potion is spent before launch; where the skull hits it deals its hit and blast and
 * leaves a cloud of the potion at full duration. Harmful effects reach only what the thrower may hurt, helpful ones the
 * thrower and allies, and Harming and Healing keep the undead rules.
 */
public final class SkullFlask extends PairAbility<SkullFlask.Config> {
  private static final Set<Id> FLASKS = Set.of(Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"));
  private static final Id FLASK_LAYER = LayerLook.declare(Id.adapt("nether/skull_flask"), LayerLook.item(LayerLook.Anchor.HEAD));
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private final Map<UUID, Load> flying = new ConcurrentHashMap<>();

  public SkullFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().cloudRadiusByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().cloudTicksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsItemUse() || e.hand() != Hand.MAIN_HAND || !player.isSneaking() || e.item() == null
        || !FLASKS.contains(e.item().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.eyeLocation(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    if (e == null || held == null || held.isEmpty() || !FLASKS.contains(held.type())) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = Brews.effects(held);
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    ItemRef shown = held.copy();
    Rgb tint = tint(shown);
    Load load = new Load(player, effects, level, tint);
    spend(player, held);
    Loc eye = player.eyeLocation();
    Vec3 dir = eye.direction();
    NetherKit.SkullShot shot = new NetherKit.SkullShot(getConfig().directDamage, getConfig().blastRadius,
        getConfig().witherAmplifier, getConfig().witherTicks, (LivingRef living) -> blasts(player, living));
    EntityRef skull = NetherKit.conjureSkull(this, player, eye.add(dir), dir, shot,
        (NetherSkullToss.Impact impact) -> burst(load, impact.at()));
    if (skull == null) {
      refund(player, shown);
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    flying.put(skull.uuid(), load);
    if (LayerPort.current().available()) {
      LayerPort.current().show(skull, LayerSpec.of(FLASK_LAYER).item(shown));
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cue(eye.add(dir), new FxCue(NetherDeclarations.Cues.SKULL_FLASK_THROW, FxArgs.builder()
            .vector("direction", dir)
            .color("tint", tint)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.SOUL_FIRE_FLAME, 3, 0D, 0D, 0D, 0.1D, 0.02D)
            .sound(Sounds.ENTITY_WITHER_SHOOT, 0.4F, 1.6F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    Load load = flying.get(e.projectile().uuid());
    if (load == null) {
      return;
    }
    Loc at = e.hitEntity() != null ? e.hitEntity().location() : e.hitBlock() != null ? e.hitBlock().center()
        : e.projectile().location();
    burst(load, at);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (!flying.isEmpty()) {
      flying.remove(e.entity().uuid());
    }
  }

  @Override
  public void unregister() {
    flying.clear();
    super.unregister();
  }

  private boolean blasts(PlayerRef thrower, LivingRef living) {
    return WitchsShelf.hostile(living) || living instanceof PlayerRef && !TargetRules.isAlly(thrower, living);
  }

  private static Rgb tint(ItemRef flask) {
    Rgb colour = flask.potionContents().map((PotionContents contents) -> contents.color())
        .orElse(null);
    return colour == null ? SkillMaterial.BREWING_GLASS : colour;
  }

  private static void spend(PlayerRef player, ItemRef held) {
    if (player.gameMode() == GameMode.CREATIVE) {
      return;
    }
    held.setAmount(held.amount() - 1);
    player.inventory().setMainHand(held);
  }

  private static void refund(PlayerRef player, ItemRef flask) {
    if (player.gameMode() == GameMode.CREATIVE) {
      return;
    }
    ItemRef held = player.inventory().mainHand();
    if (held == null || held.isEmpty()) {
      player.inventory().setMainHand(flask);
    } else {
      held.setAmount(held.amount() + 1);
      player.inventory().setMainHand(held);
    }
  }

  /** The skull's landing: a cloud of the potion that doses each creature once as it stands in it. */
  private void burst(Load load, Loc at) {
    if (!load.spent.compareAndSet(false, true)) {
      return;
    }
    flying.values().remove(load);
    PlayerRef thrower = load.thrower;
    double radius = byLevel(getConfig().cloudRadiusByLevel, load.level);
    int ticks = byLevel(getConfig().cloudTicksByLevel, load.level);
    Set<UUID> dosed = new HashSet<>();
    pulse(load, at, radius, dosed, ticks);
    if (FieldPort.current().available()) {
      FieldPort.current().open(at, FieldSpec.builder(AdaptIds.EntityStyles.FIELD, radius)
          .shape(FieldSpec.Shape.CYLINDER, 1.5D)
          .lifetimeTicks(ticks)
          .owner(thrower)
          .args(FxArgs.builder().id("look", NetherDeclarations.Cues.SKULL_FLASK).color("tint", load.tint).build())
          .build());
    }
    fx(at.add(0D, 0.3D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, thrower)
        .particle(Particles.SOUL_FIRE_FLAME, 6, 0D, 0.2D, 0D, radius * 0.4D, 0.02D)
        .sound(SPLASH_BREAK, 0.6F, 1F);
  }

  private void pulse(Load load, Loc at, double radius, Set<UUID> dosed, int ticksLeft) {
    for (EntityRef nearby : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (nearby instanceof LivingRef living && !living.isDead() && living.location().distanceSquared(at) <= radius * radius
          && dosed.add(living.uuid())) {
        dose(load.thrower, living, load.effects);
      }
    }
    int period = Math.max(1, getConfig().pulseTicks);
    if (ticksLeft > period) {
      AdaptApi.scheduler().runAt(at, () -> pulse(load, at, radius, dosed, ticksLeft - period), period);
    }
  }

  /** Gives {@code living} what the cloud holds for it: harmful effects if the thrower may hurt it, helpful ones if an ally. */
  private void dose(PlayerRef thrower, LivingRef living, List<EffectInstance> effects) {
    boolean ally = TargetRules.isAlly(thrower, living);
    boolean harms = !ally && blasts(thrower, living) && !isProtectedFriendly(thrower, living) && canDamageTarget(thrower, living);
    boolean undead = living.has(EntityTrait.UNDEAD);
    List<EffectInstance> given = new ArrayList<>();
    for (EffectInstance effect : effects) {
      boolean harmful = Brews.harmful(effect.type());
      if (harmful ? !harms : !ally) {
        continue;
      }
      given.add(effect);
      double power = 1 << Math.min(4, effect.amplifier());
      if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
        if (undead) {
          living.heal(6D * power);
        } else {
          living.damage(6D * power, MAGIC, thrower);
        }
      } else if (Brews.INSTANT_HEALTH.equals(effect.type())) {
        if (undead) {
          living.damage(4D * power, MAGIC, thrower);
        } else {
          living.heal(4D * power);
        }
      } else if (!Brews.instant(effect.type())) {
        Brews.give(living, effect);
      }
    }
    if (!given.isEmpty()) {
      BrewHits.record(thrower, living, given);
    }
  }

  private record Load(PlayerRef thrower, List<EffectInstance> effects, int level, Rgb tint, AtomicBoolean spent) {
    private Load(PlayerRef thrower, List<EffectInstance> effects, int level, Rgb tint) {
      this(thrower, effects, level, tint, new AtomicBoolean());
    }
  }

  @ConfigDescription("Sneak-right-click with a splash or lingering potion to throw it as a wither skull that bursts into a cloud of it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the cloud in blocks, at levels 1, 2 and 3.", impact = "Higher values reach more of a crowd.")
    double[] cloudRadiusByLevel = {3D, 3.5D, 4D};
    @ConfigDoc(value = "How long the cloud keeps dosing newcomers, in ticks, at levels 1, 2 and 3.", impact = "Higher values catch more creatures walking in.")
    int[] cloudTicksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Damage the skull deals to the creature it strikes.", impact = "Higher values hit the struck creature harder.")
    double directDamage = NetherSkullToss.DIRECT_DAMAGE;
    @ConfigDoc(value = "Radius of the skull's blast in blocks.", impact = "Higher values widen the blast around the impact.")
    double blastRadius = 2.5D;
    @ConfigDoc(value = "Wither level the struck creature gets, 0 for Wither I.", impact = "Higher values wither the struck creature harder.")
    int witherAmplifier = 0;
    @ConfigDoc(value = "How long the struck creature withers, in ticks. 0 gives no Wither.", impact = "Higher values wither the struck creature longer.")
    int witherTicks = 0;
    @ConfigDoc(value = "Ticks between two checks of who stands in the cloud.", impact = "Lower values catch newcomers sooner at a small cost.")
    int pulseTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
