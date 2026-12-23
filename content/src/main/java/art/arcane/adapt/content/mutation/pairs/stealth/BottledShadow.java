package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Brewing, second ability: drinking Invisibility gives Deep Veil for the potion's length. Creatures
 * count you hidden at any speed and notice you only from close by, an attack shows you for a moment, and a hit on you
 * ends it. The cooldown starts when Deep Veil ends. Players keep vanilla Invisibility's particles, footsteps and armor.
 */
public final class BottledShadow extends PairAbility<BottledShadow.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final Id POTION = Id.minecraft("potion");
  private static final Rgb WISP = new Rgb(0x8A, 0x80, 0xA6);
  private static final long START_GRACE_MILLIS = 150L;
  private final Map<UUID, Veil> veils = new ConcurrentHashMap<>();
  private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();
  private final Map<UUID, Long> shown = new ConcurrentHashMap<>();
  private Subscription seen = Subscription.NONE;

  public BottledShadow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    setInterval(250L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().maxMillisByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().noticeRadius, 0), 2);
    statLore(v, Format.duration(getConfig().cooldownMillis, 0), 3);
  }

  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  protected void onRuntimeActivated() {
    seen = StealthCore.contributeSeen(getId(), this::noticed);
  }

  /** Deep Veil hides from every creature except a mob within the notice radius, and from none while an attack shows you. */
  private boolean noticed(PlayerRef player, LivingRef observer) {
    if (!deep(player)) {
      return false;
    }
    Long until = shown.get(player.uuid());
    return (until != null && until > AdaptApi.clock().millis())
        || (observer instanceof MobRef && observer.location().distance(player.location()) <= getConfig().noticeRadius);
  }

  /** Whether the player is inside Deep Veil now. */
  boolean deep(PlayerRef player) {
    Veil veil = veils.get(player.uuid());
    long now = AdaptApi.clock().millis();
    return veil != null && veil.until > now && (now - veil.start < START_GRACE_MILLIS || player.hasEffect(INVISIBILITY));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    int length = e.isCancelled() || !POTION.equals(e.item().type()) ? 0 : invisibility(Brews.effects(e.item()));
    if (length <= 0 || getActiveLevel(player) <= 0) {
      return;
    }
    Veil active = veils.get(player.uuid());
    if (active != null && active.until <= AdaptApi.clock().millis()) {
      end(player);
    } else if (active != null) {
      return;
    }
    Long ready = readyAt.get(player.uuid());
    if (ready != null && ready > AdaptApi.clock().millis()) {
      return;
    }
    fire(player, null, player.location(), false, new Drink(length));
  }

  @Override
  public Outcome run(BlockUse use) {
    Drink drink = context(Drink.class);
    PlayerRef player = use.player();
    if (drink == null) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    long limit = byLevel(getConfig().maxMillisByLevel, use.level());
    veils.put(player.uuid(), new Veil(now, now + Math.min(limit, drink.ticks() * 50L)));
    StealthKit.shakeOffBeyond(player, getConfig().noticeRadius, getConfig().shakeOffRadius);
    cue(player.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("bottled_shadow"), FxArgs.builder()
            .number("phase", 0D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.dust(WISP, 0.9F), 10, 0.3D));
    return Outcome.QUIET;
  }

  /** Creatures that cannot notice the veiled player cannot pick them as a target either. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!e.isCancelled() && e.target() instanceof PlayerRef player && e.entity() instanceof MobRef mob && deep(player)
        && StealthKit.unseenBy(player, mob)) {
      StealthKit.refuseTarget(e, player);
    }
  }

  /** An attack by the veiled player shows them for the reveal time. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef striker = e.damager() instanceof PlayerRef player ? player
        : e.damager() instanceof ProjectileRef arrow && arrow.shooter() instanceof PlayerRef shooter ? shooter : null;
    if (e.isCancelled() || striker == null || !deep(striker)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    shown.put(striker.uuid(), now + getConfig().revealMillis);
    cue(striker.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("bottled_shadow"), FxArgs.builder()
        .number("phase", 1D).build()), FxPriority.TRAIL, FxKind.AESTHETIC, striker, (FxEmitter fx) -> {
    });
  }

  /** Any damage that lands on the veiled player ends Deep Veil. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.finalDamage() > 0D && e.entity() instanceof PlayerRef player && veils.containsKey(player.uuid())) {
      end(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.entity() instanceof PlayerRef player && INVISIBILITY.equals(e.modifiedType())
        && (e.action() == EntityPotionEffectEvent.Action.REMOVED || e.action() == EntityPotionEffectEvent.Action.CLEARED)) {
      end(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    end(e.player());
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (Map.Entry<UUID, Veil> entry : veils.entrySet()) {
      PlayerRef player = StealthKit.online(entry.getKey());
      if (player == null || entry.getValue().until <= now
          || (now - entry.getValue().start >= START_GRACE_MILLIS && !player.hasEffect(INVISIBILITY))) {
        end(entry.getKey(), player);
      }
    }
    readyAt.values().removeIf((Long ready) -> ready <= now);
    shown.values().removeIf((Long until) -> until <= now);
  }

  private void end(PlayerRef player) {
    end(player.uuid(), player);
  }

  /** A delayed sweep must not extend the wait past the natural expiry plus the cooldown. */
  private void end(UUID id, PlayerRef player) {
    Veil ended = veils.remove(id);
    if (ended == null) {
      return;
    }
    shown.remove(id);
    long now = AdaptApi.clock().millis();
    long ready = Math.min(now, ended.until) + getConfig().cooldownMillis;
    readyAt.put(id, ready);
    if (ready > now && player != null && player.isOnline()) {
      HudStatus.cooldown(player, this, ready - now);
    }
  }

  private static int invisibility(List<EffectInstance> effects) {
    for (EffectInstance effect : effects) {
      if (INVISIBILITY.equals(effect.type())) {
        return effect.isInfinite() ? Integer.MAX_VALUE / 100 : effect.durationTicks();
      }
    }
    return 0;
  }

  @Override
  public void unregister() {
    seen.cancel();
    veils.clear();
    readyAt.clear();
    shown.clear();
    super.unregister();
  }

  private record Drink(int ticks) {
  }

  private record Veil(long start, long until) {
  }

  @ConfigDescription("Drinking a potion of Invisibility gives Deep Veil for its length: hidden from creatures at any speed, noticed only from close by, shown for a moment after each attack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest Deep Veil lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let a long potion hide you longer.")
    long[] maxMillisByLevel = {60_000L, 120_000L, 180_000L};
    @ConfigDoc(value = "Blocks within which a mob still notices you in Deep Veil.", impact = "Higher values make close contact riskier.")
    double noticeRadius = 2D;
    @ConfigDoc(value = "Blocks around you within which creatures after you lose you as Deep Veil starts.", impact = "Higher values shake off mobs farther away.")
    double shakeOffRadius = 24D;
    @ConfigDoc(value = "How long an attack shows you, in milliseconds.", impact = "Higher values keep you visible longer after a strike.")
    long revealMillis = 1_000L;
    @ConfigDoc(value = "Time after Deep Veil ends before it can start again, in milliseconds.", impact = "Higher values cut how often you can be hidden.")
    long cooldownMillis = 180_000L;
  }
}
