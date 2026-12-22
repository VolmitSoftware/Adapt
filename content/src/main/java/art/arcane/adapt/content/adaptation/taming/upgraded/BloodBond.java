package art.arcane.adapt.content.adaptation.taming.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor;
import art.arcane.adapt.content.adaptation.taming.TameLastStand;
import art.arcane.adapt.content.adaptation.taming.TamePainShare;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TamingLastBreath;
import art.arcane.adapt.content.adaptation.taming.TamingPreferences;
import art.arcane.adapt.content.adaptation.taming.TamingSharedPain;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

/**
 * Shared Pain, Guardian Instinct and Last Breath fused: your damage spreads across nearby pets, a pet leaps in front of
 * shots aimed at you, and a pet that would die stays at 1 HP and returns to you.
 */
public class BloodBond extends SkillUpgrade<BloodBond.Config> {
  public static final Id ID = Id.adapt("taming/upgrade/blood_bond");

  private static final List<Sharers> EXTRA_SHARERS = new CopyOnWriteArrayList<>();
  private static final List<ToDoubleFunction<PlayerRef>> SHARE_RANGES = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, LivingRef>> INTERCEPT_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, MobRef>> LAST_STAND_LISTENERS = new CopyOnWriteArrayList<>();

  private final TamePainShare painShare = new TamePainShare(this, cooldowns());
  private final TameInterceptor interceptor = new TameInterceptor(this);
  private final Cooldowns interceptCooldowns = cooldowns();
  private final Cooldowns saveCooldowns = cooldowns();
  private final TameLastStand lastStand = new TameLastStand(this, saveCooldowns, (PlayerRef owner, EntityRef attacker) -> {
    addStat(owner, "taming.blood-bond.saves", 1);
  });

  public BloodBond() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("name_tag"));
  }

  /** Sharers that are not loaded entities, such as pocketed pets, asked for every hit an owner takes. */
  @FunctionalInterface
  public interface Sharers {
    List<Sharer> sharers(PlayerRef owner);
  }

  /** One extra sharer: its part of a hit is {@code factor} of the share, written back through {@link #setHealth}. */
  public interface Sharer {
    double health();

    double factor();

    void setHealth(double health);
  }

  /**
   * Adds sharers that are not entities. Their part comes out of what the loaded pets left of the share, stops at the
   * pet health floor and pays no Taming XP.
   */
  public static Subscription extraSharers(Sharers sharers) {
    EXTRA_SHARERS.add(sharers);
    return () -> EXTRA_SHARERS.remove(sharers);
  }

  /** Lets an ability widen the share radius per player; the widest answer wins. */
  public static Subscription shareRange(ToDoubleFunction<PlayerRef> radius) {
    SHARE_RANGES.add(radius);
    return () -> SHARE_RANGES.remove(radius);
  }

  /** Hears every accepted intercept with the owner and the pet that took the shot. */
  public static Subscription onIntercept(BiConsumer<PlayerRef, LivingRef> listener) {
    INTERCEPT_LISTENERS.add(listener);
    return () -> INTERCEPT_LISTENERS.remove(listener);
  }

  /** Hears every pet Blood Bond's Last Breath saves, on the pet's thread, after it is left at 1 health. */
  public static Subscription onLastStand(BiConsumer<PlayerRef, MobRef> saved) {
    LAST_STAND_LISTENERS.add(saved);
    return () -> LAST_STAND_LISTENERS.remove(saved);
  }

  /** Tells the intercept listeners that {@code pet} took a shot for {@code owner}; for intercepts made outside Blood Bond. */
  public void intercepted(PlayerRef owner, LivingRef pet) {
    for (BiConsumer<PlayerRef, LivingRef> listener : INTERCEPT_LISTENERS) {
      listener.accept(owner, pet);
    }
  }

  /** Claims the owner's one intercept gate: true and marked when it was ready, false when an intercept is too recent. */
  public boolean tryIntercept(PlayerRef owner) {
    long cooldownMillis = (long) getConfig().interceptCooldownMillis;
    if (!interceptCooldowns.isReady(owner.uuid(), cooldownMillis)) {
      return false;
    }
    interceptCooldowns.mark(owner.uuid(), cooldownMillis);
    return true;
  }

  /** Whether Last Breath would catch a lethal hit on {@code pet} right now: its online owner holds Blood Bond and the pet's save is ready. */
  public boolean saveReady(EntityRef pet) {
    if (!(pet instanceof LivingRef living) || !living.isValid() || living.isDead() || !pet.has(EntityTrait.TAMEABLE)
        || !AdaptApi.platform().host().animals().isTamed(pet)) {
      return false;
    }
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    int level = owner == null ? 0 : getActiveLevel(owner);
    return level > 0 && TamePets.accepts(this, owner, pet.type())
        && saveCooldowns.isReady(pet.uuid(), getSaveCooldownMillis(level));
  }

  /** Tests the actual save cooldown even during a death event, when the pet is no longer alive. */
  public boolean saveSpent(PlayerRef owner, LivingRef pet) {
    int level = getActiveLevel(owner);
    return level > 0 && owner.uuid().equals(pet.tameOwner())
        && !saveCooldowns.isReady(pet.uuid(), getSaveCooldownMillis(level));
  }

  /** Brings the end of {@code pet}'s save cooldown {@code millis} sooner; a ready save stays one save. */
  public void reduceSaveCooldown(PlayerRef owner, LivingRef pet, long millis) {
    int level = getActiveLevel(owner);
    if (level > 0 && millis > 0L && owner.uuid().equals(pet.tameOwner())) {
      saveCooldowns.shorten(pet.uuid(), getSaveCooldownMillis(level), millis);
    }
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, TamingPreferences.PETS, TamingPreferences.HEALTH);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getSharePercent(level), 0), 1);
    statLore(v, Format.pc(getInterceptChance(level), 0), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getSaveCooldownMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    lastStand.reshow(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    lastStand.reshow(e.player());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void onProtectedWindow(EntityDamageEvent e) {
    lastStand.guard(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    int invulnTicks = Math.max(10, getConfig().invulnTicks);
    LivingRef saved = lastStand.save(e, this::getSaveCooldownMillis, invulnTicks);
    if (saved != null) {
      UUID ownerId = saved.tameOwner();
      PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
      if (owner != null) {
        cue(owner, MutationCue.BOON);
        if (saved instanceof MobRef mob) {
          for (BiConsumer<PlayerRef, MobRef> listener : LAST_STAND_LISTENERS) {
            listener.accept(owner, mob);
          }
        }
      }
      TamingLastBreath.holdSaving(saved, invulnTicks);
      LingeringSound lingering = linger(saved);
      AdaptApi.scheduler().runEntity(saved, lingering::stop, invulnTicks);
      return;
    }

    if (!(e.entity() instanceof PlayerRef owner) || e.finalDamage() <= TamePainShare.MINIMUM_TRANSFER) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    double share = e.finalDamage() * getSharePercent(level);
    double transferred = painShare.shareHit(e, owner, getSharePercent(level), getShareRadius(owner),
        getConfig().petHealthFloor, TamePainShare.petLimit(getConfig().maxPets));
    double extra = EXTRA_SHARERS.isEmpty() ? 0D : shareWithExtras(e, owner, share, share - Math.max(0D, transferred));
    if (transferred <= TamePainShare.MINIMUM_TRANSFER) {
      if (extra > TamePainShare.MINIMUM_TRANSFER) {
        cue(owner, MutationCue.FIGHT);
      }
      return;
    }
    addStat(owner, "taming.blood-bond.damage-shared", transferred);
    if (e instanceof EntityDamageByEntityEvent byEntity) {
      xpFromAttacker(owner, byEntity.damager(), transferred * getConfig().xpPerSharedDamage);
    }
    cue(owner, MutationCue.FIGHT);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef owner) || !(e.damager() instanceof ProjectileRef)) {
      return;
    }
    int level = getActiveLevel(owner);
    double damage = e.finalDamage();
    if (level <= 0 || damage <= 0 || Math.random() > getInterceptChance(level)) {
      return;
    }
    UUID ownerId = owner.uuid();
    long cooldownMillis = (long) getConfig().interceptCooldownMillis;
    if (!interceptCooldowns.isReady(ownerId, cooldownMillis)) {
      return;
    }
    LivingRef pet = interceptor.intercept(owner, e.damager(), damage, getConfig().radius, getConfig().petReduction, getConfig().leapStrength);
    if (pet == null) {
      return;
    }
    interceptCooldowns.mark(ownerId, cooldownMillis);
    e.setCancelled(true);
    intercepted(owner, pet);
    addStat(owner, "taming.blood-bond.intercepts", 1);
    xpFromAttacker(owner, e.damager(), damage * getConfig().xpPerInterceptedDamage);
    cue(owner, MutationCue.FIGHT);
  }

  public double getSharePercent(int level) {
    return TamingSharedPain.clampRedirectPercent(getConfig().sharePercentBase + (level * getConfig().sharePercentPerLevel),
        getConfig().maxSharePercent);
  }

  public double getShareRadius() {
    return getConfig().radius;
  }

  /** The share radius for {@code player}: the configured one, or the widest a registered ability gives them. */
  public double getShareRadius(PlayerRef player) {
    double radius = getShareRadius();
    for (ToDoubleFunction<PlayerRef> widen : SHARE_RANGES) {
      double wider = widen.applyAsDouble(player);
      if (Double.isFinite(wider)) {
        radius = Math.max(radius, wider);
      }
    }
    return radius;
  }

  /** Spreads up to {@code left} of the share over the extra sharers and takes it off the hit; returns what they took. */
  private double shareWithExtras(EntityDamageEvent e, PlayerRef owner, double share, double left) {
    double remaining = left;
    double taken = 0D;
    for (Sharers source : EXTRA_SHARERS) {
      for (Sharer sharer : source.sharers(owner)) {
        double part = Math.min(remaining, Math.min(share * Math.max(0D, sharer.factor()), sharer.health() - getConfig().petHealthFloor));
        if (part <= TamePainShare.MINIMUM_TRANSFER) {
          continue;
        }
        sharer.setHealth(sharer.health() - part);
        remaining -= part;
        taken += part;
      }
    }
    double landing = e.finalDamage();
    if (taken > TamePainShare.MINIMUM_TRANSFER && landing > 0D) {
      e.setDamage(e.damage() * (Math.max(0D, landing - taken) / landing));
    }
    return taken;
  }

  public double getInterceptChance(int level) {
    return Math.min(getConfig().maxInterceptChance, getConfig().interceptChanceBase + (level * getConfig().interceptChancePerLevel));
  }

  long getSaveCooldownMillis(int level) {
    return TamingLastBreath.cooldownMillis(level / (double) getMaxLevel(), getConfig().saveCooldownMillisBase,
        getConfig().saveCooldownMillisReduction, getConfig().minimumSaveCooldownMillis);
  }

  @ConfigDescription("Pets share your damage, intercept shots aimed at you, and return to you at 1 HP instead of dying.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Share of your incoming damage spread across nearby pets before level scaling.", impact = "Higher values move more of every hit onto your pets.")
    double sharePercentBase = 0.25;
    @ConfigDoc(value = "Share of incoming damage added per level.", impact = "Higher values reward higher levels more.")
    double sharePercentPerLevel = 0.1;
    @ConfigDoc(value = "Highest share of a hit your pets can take.", impact = "Caps the shared damage.")
    double maxSharePercent = 0.6;
    @ConfigDoc(value = "Health each pet keeps before it stops taking shared damage.", impact = "Higher values protect pets more and share less.")
    double petHealthFloor = 2.0;
    @ConfigDoc(value = "Radius in blocks searched for pets that share damage or intercept shots.", impact = "Higher values let farther pets help.")
    double radius = 12.0;
    @ConfigDoc(value = "Most pets that share one hit, capped at 16.", impact = "Higher values spread damage more thinly.")
    int maxPets = 8;
    @ConfigDoc(value = "Chance a pet intercepts a shot before level scaling.", impact = "Higher values make intercepts more common.")
    double interceptChanceBase = 0.4;
    @ConfigDoc(value = "Intercept chance added per level.", impact = "Higher values reward higher levels more.")
    double interceptChancePerLevel = 0.15;
    @ConfigDoc(value = "Highest intercept chance at any level.", impact = "Caps the intercept chance.")
    double maxInterceptChance = 0.85;
    @ConfigDoc(value = "Share of an intercepted shot the pet does not take.", impact = "Higher values make intercepts cheaper for the pet.")
    public double petReduction = 0.6;
    @ConfigDoc(value = "Leap velocity of a pet intercepting a shot.", impact = "Higher values make the pet lunge harder.")
    double leapStrength = 0.8;
    @ConfigDoc(value = "Time between two intercepts, in milliseconds.", impact = "Lower values let pets block more of a barrage.")
    double interceptCooldownMillis = 1000;
    @ConfigDoc(value = "Per-pet time between two saves at level 1, in milliseconds.", impact = "Higher values make saves rarer.")
    double saveCooldownMillisBase = 240000;
    @ConfigDoc(value = "Save cooldown removed at the top level, in milliseconds.", impact = "Higher values shorten the cooldown faster as you level.")
    double saveCooldownMillisReduction = 180000;
    @ConfigDoc(value = "Shortest per-pet save cooldown, in milliseconds.", impact = "Lower values allow more frequent saves.")
    double minimumSaveCooldownMillis = 45000;
    @ConfigDoc(value = "Ticks a saved pet cannot be hurt, at least 10.", impact = "Higher values give the pet longer to escape.")
    int invulnTicks = 60;
    @ConfigDoc(value = "Skill XP per point of damage your pets share.", impact = "Higher values reward fighting beside your pets.")
    double xpPerSharedDamage = 2.0;
    @ConfigDoc(value = "Skill XP per point of damage a pet intercepts.", impact = "Higher values reward intercepts.")
    double xpPerInterceptedDamage = 2.0;
  }
}
