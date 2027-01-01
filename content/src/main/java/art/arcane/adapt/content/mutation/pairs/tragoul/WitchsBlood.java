package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReactiveDamage;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Brewing, second ability: throwing a harmful splash or lingering potion coats your blood with its
 * harmful components, and for a while every melee hit you land and every attacker Crimson Tide's thorns strike catches
 * a short dose of it.
 */
public final class WitchsBlood extends PairAbility<WitchsBlood.Config> {
  private static final Set<Id> THROWN = Set.of(Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"));
  private static final Id INSTANT_DAMAGE = Brews.INSTANT_DAMAGE;
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final long TICK_MILLIS = 50L;
  private static final int DOSE_RING_TICKS = 14;

  private final Map<UUID, Coating> coatings = playerState();
  private Subscription thorns = Subscription.NONE;

  public WitchsBlood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    requires(CrimsonTide.ID);
    setInterval(1_000L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().coatingTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().applyTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    thorns = CrimsonTide.onThorns(getId(), (PlayerRef owner, LivingRef attacker) -> {
      if (getActiveLevel(owner) > 0) {
        fire(owner, attacker, attacker.location(), false);
      }
    });
  }

  @Override
  public void unregister() {
    thorns.cancel();
    coatings.clear();
    super.unregister();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> drip(player));
      }
    }
  }

  /** A thrown harmful splash or lingering potion becomes the player's coating, replacing the last one. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef potion = e.projectile();
    if (e.isCancelled() || !THROWN.contains(potion.type()) || !(potion.shooter() instanceof PlayerRef player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !requirementsMet(player)) {
      return;
    }
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(potion.item())) {
      if (Brews.harmful(effect.type())) {
        harmful.add(effect);
      }
    }
    if (harmful.isEmpty()) {
      return;
    }
    long end = now() + byLevel(getConfig().coatingTicksByLevel, level) * TICK_MILLIS;
    coatings.put(player.uuid(), new Coating(List.copyOf(harmful), end));
  }

  /** A melee hit the target did not block catches the coating. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.finalDamage() <= 0D || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || (e.cause() != DamageCause.ENTITY_ATTACK
        && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK) || AbilityDamage.dealing() || TragoulReactiveDamage.isActive()
        || getActiveLevel(player) <= 0 || coating(player) == null) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Coating coating = coating(player);
    if (coating == null || !(use.target() instanceof LivingRef target) || !dosable(player, target)
        || !coating.ready(target, now(), cooldown(target))) {
      return Outcome.MISSED;
    }
    int level = use.level();
    boolean other = target instanceof PlayerRef;
    int ticks = byLevel(getConfig().applyTicksByLevel, level);
    boolean landed = false;
    Rgb tint = EffectTints.of(coating.effects().get(0).type());
    for (EffectInstance effect : coating.effects()) {
      if (other && getConfig().playerDenied.contains(effect.type().toString())) {
        continue;
      }
      if (effect.type().equals(INSTANT_DAMAGE)) {
        landed |= damage(player, target);
      } else if (!Brews.instant(effect.type())) {
        landed |= dose(target, effect, ticks, other);
      }
    }
    if (!landed) {
      return Outcome.MISSED;
    }
    coating.stamp(target, now());
    Loc at = target.location().add(0D, target.height() * 0.6D, 0D);
    TragoulCues.play(this, at, TragOulDeclarations.CUE_WITCHS_BLOOD, FxArgs.builder().integer("phase", 1)
        .color("tint", tint).build(), FxPriority.TRAIL, player,
        (FxEmitter fx) -> fx.dustBurst(tint, 4, 0.25D, 1F).sound(SPLASH_BREAK, 0.12F, 1.5F));
    GearRigs.girdle(this, target, target.width() * 0.5D + 0.2D, target.width() * 0.5D + 0.6D, GearRigs.glass(tint), DOSE_RING_TICKS,
        FxKind.AESTHETIC, player, GearRigs.EVERYONE);
    return Outcome.QUIET;
  }

  /** Whether {@code player}'s coating is live; false once it ran out. */
  boolean coated(PlayerRef player) {
    return coating(player) != null;
  }

  /** Shows the dripping hands of a coated player to everyone nearby. */
  void drip(PlayerRef player) {
    Coating coating = coating(player);
    if (coating == null || !player.isOnline()) {
      return;
    }
    Loc at = player.location();
    Rgb tint = EffectTints.of(coating.effects().get(0).type());
    TragoulCues.play(this, at, TragOulDeclarations.CUE_WITCHS_BLOOD, FxArgs.builder().integer("phase", 0)
        .color("tint", tint).build(), FxPriority.AMBIENT, player,
        (FxEmitter fx) -> fx.dustBurst(tint, 3, 0.3D, 0.8F));
  }

  private boolean dosable(PlayerRef player, LivingRef target) {
    if (!target.isValid() || target.isDead() || target.uuid().equals(player.uuid()) || !canDamageTarget(player, target)) {
      return false;
    }
    if (target instanceof PlayerRef other) {
      return !player.isOnTeamWith(other);
    }
    return !TargetRules.claimed(target) && !TargetRules.isAlly(player, target);
  }

  private long cooldown(LivingRef target) {
    return target instanceof PlayerRef ? getConfig().playerCooldownMillis : getConfig().perTargetCooldownMillis;
  }

  private boolean damage(PlayerRef player, LivingRef target) {
    double amount = getConfig().instantDamage;
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead()) {
        AbilityDamage.dealAs(target, amount, MAGIC, player);
      }
    });
    return amount > 0D;
  }

  private boolean dose(LivingRef target, EffectInstance effect, int ticks, boolean other) {
    int length = ticks;
    int amplifier = effect.amplifier();
    if (effect.type().equals(LEVITATION)) {
      length = Math.min(length, getConfig().levitationTicks);
    }
    if (other) {
      length = Math.min(length, getConfig().playerMaxTicks);
      amplifier = Math.min(amplifier, getConfig().playerMaxAmplifier);
    }
    int doseTicks = length;
    int doseAmplifier = amplifier;
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead()) {
        target.addEffect(EffectInstance.of(effect.type(), doseTicks, doseAmplifier).withParticles(true));
      }
    });
    return doseTicks > 0;
  }

  private @Nullable Coating coating(PlayerRef player) {
    Coating coating = coatings.get(player.uuid());
    if (coating != null && coating.end() <= now()) {
      coatings.remove(player.uuid(), coating);
      return null;
    }
    return coating;
  }

  private static long now() {
    return AdaptApi.clock().tick() * TICK_MILLIS;
  }

  private record Coating(List<EffectInstance> effects, long end, Map<UUID, Long> doses) {
    Coating(List<EffectInstance> effects, long end) {
      this(effects, end, new ConcurrentHashMap<>());
    }

    boolean ready(LivingRef target, long now, long cooldownMillis) {
      Long last = doses.get(target.uuid());
      return last == null || now - last >= cooldownMillis;
    }

    void stamp(LivingRef target, long now) {
      doses.put(target.uuid(), now);
    }
  }

  @ConfigDescription("Throwing a harmful potion coats your blood: your melee hits and the attackers your thorns strike catch short doses of it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the coating lasts after a throw, at levels 1, 2 and 3.", impact = "Higher values keep the blood coated longer.")
    int[] coatingTicksByLevel = {400, 600, 800};
    @ConfigDoc(value = "Ticks each dose lasts, at levels 1, 2 and 3.", impact = "Higher values keep hit mobs afflicted longer.")
    int[] applyTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Milliseconds before the same mob can catch another dose.", impact = "Higher values stop rapid hits from refreshing doses.")
    long perTargetCooldownMillis = 1_000L;
    @ConfigDoc(value = "Damage a coated Instant Damage component deals per hit.", impact = "Higher values make a harming brew bite harder.")
    double instantDamage = 2D;
    @ConfigDoc(value = "Longest a Levitation dose lasts, in ticks.", impact = "Higher values lift hit mobs for longer.")
    int levitationTicks = 20;
    @ConfigDoc(value = "Highest amplifier a dose gives another player; 0 is level I.", impact = "Higher values make duels harsher.")
    int playerMaxAmplifier = 0;
    @ConfigDoc(value = "Longest a dose lasts on another player, in ticks.", impact = "Higher values lengthen doses in duels.")
    int playerMaxTicks = 30;
    @ConfigDoc(value = "Milliseconds before the same player can catch another dose.", impact = "Higher values space doses out in duels.")
    long playerCooldownMillis = 3_000L;
    @ConfigDoc(value = "Effects that are never given to another player.", impact = "Removing an entry lets that effect reach players.")
    List<String> playerDenied = List.of("minecraft:blindness", "minecraft:darkness", "minecraft:nausea",
        "minecraft:levitation");
  }
}
