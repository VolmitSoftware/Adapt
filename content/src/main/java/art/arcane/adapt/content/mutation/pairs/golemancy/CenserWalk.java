package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Brewing, second ability: a splash or lingering potion you throw onto one of your golems is soaked
 * instead of dosing it, and the golem wears the brew as an aura. Helpful effects keep reaching you, your pets and your
 * team near it, harmful ones keep dosing hostile mobs near it, refreshed every few seconds until the brew runs out.
 */
public final class CenserWalk extends PairAbility<CenserWalk.Config> {
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");

  private final Map<UUID, Carrier> carriers = new ConcurrentHashMap<>();

  public CenserWalk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000L, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().carriersByLevel, level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    carriers.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player, System.currentTimeMillis()));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    MobRef best = null;
    double strongest = 0D;
    for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
      if (hit.getValue() > strongest && hit.getKey() instanceof MobRef body && owns(thrower, body)) {
        best = body;
        strongest = hit.getValue();
      }
    }
    if (best != null) {
      fire(thrower, best, best.location(), false, new Soak(best, e.effects(), false, null));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(LingeringPotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    Loc cloud = e.cloud().location();
    GolemHandle golem = Golems.nearest(Golems.near(thrower.uuid(), cloud, getConfig().lingerReach, (GolemHandle h) -> true), cloud);
    if (golem != null) {
      fire(thrower, golem.entity(), golem.entity().location(), false, new Soak(golem.entity(), Brews.effects(e.item()), true, e.cloud()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    carriers.values().removeIf((Carrier carrier) -> carrier.owner.equals(e.player().uuid()));
  }

  private static boolean owns(PlayerRef player, MobRef body) {
    return Golems.of(body).filter((GolemHandle golem) -> player.uuid().equals(golem.owner())).isPresent();
  }

  /** The golem soaks the brew: it keeps the effects as an aura and is given back what the splash did to it. */
  @Override
  public Outcome run(BlockUse use) {
    Soak soak = context(Soak.class);
    PlayerRef owner = use.player();
    if (soak == null || soak.effects().isEmpty() || !soak.body().isValid()) {
      return Outcome.MISSED;
    }
    UUID golem = soak.body().uuid();
    Carrier carrier = carriers.get(golem);
    long carrying = carriers.values().stream().filter((Carrier other) -> other.owner.equals(owner.uuid())).count();
    if (carrier == null && carrying >= byLevel(getConfig().carriersByLevel, use.level())) {
      return Outcome.MISSED;
    }
    if (carrier == null) {
      carrier = new Carrier(owner.uuid(), soak.body());
      carriers.put(golem, carrier);
    }
    long now = System.currentTimeMillis();
    double seconds = byLevel(getConfig().secondsByLevel, use.level()) * BrewingLingering.durationMultiplier(owner)
        * (soak.lingering() ? getConfig().lingeringFactor : 1D);
    long lasts = (long) (Math.min(getConfig().maxSeconds, seconds) * 1000D);
    synchronized (carrier) {
      if (carrier.brews.size() >= byLevel(getConfig().slotsByLevel, use.level())) {
        carrier.brews.removeFirst();
      }
      carrier.brews.add(new Brew(List.copyOf(soak.effects()), now + lasts, now, getConfig().instantParts));
    }
    if (soak.cloud() != null) {
      soak.cloud().remove();
    } else {
      undose(soak.body(), soak.effects());
    }
    show(owner, soak.body(), soak.effects(), byLevel(getConfig().radiusByLevel, use.level()), 0);
    return Outcome.QUIET;
  }

  /** Takes back the splash's own dose: effects the golem did not already carry and the health a harming splash took. */
  private static void undose(MobRef golem, List<EffectInstance> effects) {
    double health = golem.health();
    Map<Id, EffectInstance> before = new HashMap<>();
    for (EffectInstance effect : effects) {
      before.put(effect.type(), golem.effect(effect.type()));
    }
    AdaptApi.scheduler().runEntity(golem, () -> {
      for (Map.Entry<Id, EffectInstance> prior : before.entrySet()) {
        golem.removeEffect(prior.getKey());
        if (prior.getValue() != null) {
          golem.addEffect(prior.getValue());
        }
      }
      if (golem.health() < health) {
        golem.setHealth(Math.min(health, golem.maxHealth()));
      }
    }, 1L);
  }

  /** Runs every brew of the owner's carriers that is due, and drops the ones that ran out or lost their golem. */
  void pulse(PlayerRef owner, long now) {
    int level = getActiveLevel(owner);
    for (Carrier carrier : List.copyOf(carriers.values())) {
      if (!carrier.owner.equals(owner.uuid())) {
        continue;
      }
      if (level <= 0 || !carrier.body.isValid() || carrier.body.isDead() || !requirementsMet(owner)) {
        carriers.remove(carrier.body.uuid(), carrier);
        continue;
      }
      List<Brew> due = new ArrayList<>();
      synchronized (carrier) {
        carrier.brews.removeIf((Brew brew) -> now >= brew.expiresAt);
        for (Brew brew : carrier.brews) {
          if (now >= brew.nextPulse) {
            brew.nextPulse = now + getConfig().pulseSeconds * 1000L;
            due.add(brew);
          }
        }
      }
      for (Brew brew : due) {
        brew.pulses++;
        dose(owner, carrier.body, brew, level);
      }
      if (carrier.brews.isEmpty()) {
        carriers.remove(carrier.body.uuid(), carrier);
      }
    }
  }

  private void dose(PlayerRef owner, MobRef body, Brew brew, int level) {
    double radius = byLevel(getConfig().radiusByLevel, level);
    Loc centre = body.location();
    List<LivingRef> allies = new ArrayList<>();
    List<LivingRef> hostile = new ArrayList<>();
    if (owner.location().sameWorld(centre) && owner.location().distanceSquared(centre) <= radius * radius) {
      allies.add(owner);
    }
    for (EntityRef near : body.nearbyEntities(radius, radius, radius)) {
      if (!(near instanceof LivingRef living) || near.uuid().equals(owner.uuid()) || Golems.of(near).isPresent()
          || near.location().distanceSquared(centre) > radius * radius) {
        continue;
      }
      if (living instanceof PlayerRef player ? owner.isOnTeamWith(player) : TamePets.isOwnedPet(living, owner.uuid())) {
        allies.add(living);
      } else if (WitchsShelf.hostile(living) && !TargetRules.isAlly(owner, living) && canDamageTarget(owner, living)) {
        hostile.add(living);
      }
    }
    boolean instants = brew.instantLeft > 0;
    cap(allies);
    cap(hostile);
    for (EffectInstance effect : brew.effects) {
      boolean instant = Brews.instant(effect.type());
      if (instant && !instants) {
        continue;
      }
      boolean harmful = Brews.harmful(effect.type());
      for (LivingRef target : harmful ? hostile : allies) {
        give(owner, target, effect, harmful);
      }
    }
    if (instants) {
      brew.instantLeft--;
    }
    show(owner, body, brew.effects, radius, brew.pulses);
  }

  private void cap(List<LivingRef> targets) {
    if (targets.size() > getConfig().maxTargets) {
      targets.subList(getConfig().maxTargets, targets.size()).clear();
    }
  }

  private void give(PlayerRef owner, LivingRef target, EffectInstance effect, boolean harmful) {
    double part = 1D / getConfig().instantParts;
    if (INSTANT_HEALTH.equals(effect.type())) {
      target.heal(4D * (1 << Math.min(4, effect.amplifier())) * part);
    } else if (INSTANT_DAMAGE.equals(effect.type())) {
      target.damage(6D * (1 << Math.min(4, effect.amplifier())) * part, MAGIC, owner);
    } else if (!Brews.instant(effect.type())) {
      int ticks = harmful ? getConfig().harmfulDoseTicks : getConfig().helpfulDoseTicks;
      EffectInstance dose = Brews.withDuration(effect, ticks);
      Brews.give(target, dose);
      if (harmful) {
        EffectOwners.record(target, effect.type(), owner.uuid(), 1);
        BrewHits.record(owner, target, List.of(dose));
      }
    }
  }

  private void show(PlayerRef owner, MobRef body, List<EffectInstance> effects, double radius, int pulse) {
    Rgb tint = BrewFx.color(effects);
    cue(body.location(), new FxCue(GolemancyDeclarations.CUE_CENSER_WALK, FxArgs.builder().color("tint", tint)
            .number("radius", radius).integer("pulse", pulse).flag("soak", pulse == 0).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
          fx.particle(Particles.SPLASH, pulse == 0 ? 10 : 4, 0D, 0.2D, 0D, radius * 0.4D, 0.02D);
          fx.sound(pulse == 0 ? SPLASH_BREAK : Sounds.BLOCK_BREWING_STAND_BREW, pulse == 0 ? 0.6F : 0.3F, 1.1F);
        });
  }

  /** A golem that was splashed: what the potion carries and whether it was lingering, with the cloud to take away. */
  private record Soak(MobRef body, List<EffectInstance> effects, boolean lingering, @Nullable EntityRef cloud) {
  }

  /** A golem wearing brews, for whom. */
  private static final class Carrier {
    final UUID owner;
    final MobRef body;
    final List<Brew> brews = new ArrayList<>();

    Carrier(UUID owner, MobRef body) {
      this.owner = owner;
      this.body = body;
    }
  }

  /** One brew on a golem: its effects, when it ends, when it next pulses and how many quarter pulses of instants are left. */
  private static final class Brew {
    final List<EffectInstance> effects;
    final long expiresAt;
    long nextPulse;
    int instantLeft;
    int pulses;

    Brew(List<EffectInstance> effects, long expiresAt, long nextPulse, int instantLeft) {
      this.effects = effects;
      this.expiresAt = expiresAt;
      this.nextPulse = nextPulse;
      this.instantLeft = instantLeft;
    }
  }

  @ConfigDescription("A splash or lingering potion you throw onto your golem becomes an aura it carries: helpful brews buff you and your side near it, harmful ones dose hostile mobs near it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the golem the aura reaches at levels 1, 2 and 3.", impact = "Higher values cover more of the fight.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Seconds a brew lasts on the golem at levels 1, 2 and 3, before duration multipliers.", impact = "Higher values keep the aura up longer.")
    double[] secondsByLevel = {30D, 45D, 60D};
    @ConfigDoc(value = "Factor a lingering potion lengthens the aura by.", impact = "Higher values reward lingering potions more.")
    double lingeringFactor = 1.5D;
    @ConfigDoc(value = "Most seconds one brew can last on a golem after every multiplier.", impact = "Higher values let duration boosts run longer.")
    double maxSeconds = 90D;
    @ConfigDoc(value = "Brews one golem holds at levels 1, 2 and 3; a new brew replaces the oldest.", impact = "Higher values let a golem carry more potions at once.")
    int[] slotsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Golems that carry a brew at once at levels 1, 2 and 3.", impact = "Higher values let more golems wear brews.")
    int[] carriersByLevel = {2, 3, 4};
    @ConfigDoc(value = "Seconds between two refreshes of the aura.", impact = "Lower values refresh effects more often.")
    int pulseSeconds = 3;
    @ConfigDoc(value = "Parts an instant brew such as Healing or Harming is split into, one paid each refresh.", impact = "Higher values spread the same total over more refreshes.")
    int instantParts = 4;
    @ConfigDoc(value = "Ticks a refreshed helpful effect lasts.", impact = "Higher values leave buffs on longer after you leave the aura.")
    int helpfulDoseTicks = 80;
    @ConfigDoc(value = "Ticks a refreshed harmful effect lasts.", impact = "Higher values leave debuffs on longer after a mob leaves the aura.")
    int harmfulDoseTicks = 60;
    @ConfigDoc(value = "Most creatures one refresh gives an effect to.", impact = "Higher values let a refresh reach a bigger crowd.")
    int maxTargets = 16;
    @ConfigDoc(value = "Blocks from where a lingering potion lands within which a golem soaks it.", impact = "Higher values let wider throws count.")
    double lingerReach = 3D;
  }
}
