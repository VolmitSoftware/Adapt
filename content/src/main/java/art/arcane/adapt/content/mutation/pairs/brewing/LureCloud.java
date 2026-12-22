package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Brewing leading Hunter, second ability: a lingering potion you brewed is bait. For the cloud's life, monsters around
 * it path toward its middle, up to a cap, and walk back in when pushed out. Players, pets, villagers and bosses are
 * never pulled, and the ability pays nothing itself.
 */
public final class LureCloud extends PairAbility<LureCloud.Config> {
  private static final Id SNIFF = Id.minecraft("entity.fox.sniff");
  private static final Id GROWL = Id.minecraft("entity.wolf.growl");
  private final List<Lure> lures = new CopyOnWriteArrayList<>();

  public LureCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rotten_flesh"));
    setInterval(1000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    super.unregister();
    lures.clear();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    UUID brewer = e.isCancelled() ? null : Brews.brewer(e.item());
    PlayerRef owner = brewer == null ? null : AdaptApi.platform().host().player(brewer);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, e.cloud().location(), false, new Splash(e.cloud(), BrewFx.color(e.item())));
  }

  @Override
  public Outcome run(BlockUse use) {
    Splash splash = context(Splash.class);
    if (splash == null) {
      return Outcome.MISSED;
    }
    Loc center = splash.cloud().location();
    CloudPort clouds = CloudPort.current();
    int life = Math.max(1, clouds.durationTicks(splash.cloud()) > 0 ? clouds.durationTicks(splash.cloud()) : getConfig().cloudTicks);
    double radius = clouds.radius(splash.cloud()) > 0D ? clouds.radius(splash.cloud()) : getConfig().cloudRadius;
    lures.add(new Lure(use.player().uuid(), use.level(), center, AdaptApi.clock().tick() + life, radius, splash.color()));
    cue(center, new FxCue(BrewingDeclarations.Cues.LURE_CLOUD, FxArgs.builder().color("color", splash.color())
        .number("radius", radius).integer("ticks", life).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.ring(BrewFx.swirl(splash.color()), radius * 0.8D, 24, 0.2D).sound(SNIFF, 0.3F, 0.8F));
    return Outcome.QUIET;
  }

  @Override
  public boolean hasTickDemand() {
    return !lures.isEmpty();
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    for (Lure lure : List.copyOf(lures)) {
      if (lure.until() <= now) {
        lures.remove(lure);
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(lure.owner());
      if (owner == null || getActiveLevel(owner) <= 0) {
        lures.remove(lure);
        continue;
      }
      AdaptApi.scheduler().runAt(lure.at(), () -> pull(owner, lure));
    }
  }

  /** One pass of a cloud: the nearest allowed monsters in reach, up to the cap, are sent back toward the middle. */
  private void pull(PlayerRef owner, Lure lure) {
    double reach = byLevel(getConfig().reachByLevel, lure.level());
    int cap = byLevel(getConfig().capByLevel, lure.level());
    Vec3 middle = lure.at().position();
    List<LivingRef> monsters = new ArrayList<>();
    for (EntityRef entity : lure.at().world().nearbyEntities(middle, reach, getConfig().reachHeight, reach)) {
      if (entity instanceof MobRef mob && mob.has(EntityTrait.ENEMY) && mob.isValid() && !mob.isDead()
          && mob.location().position().distance(middle) <= reach) {
        monsters.add(mob);
      }
    }
    monsters.sort(Comparator.comparingDouble((LivingRef mob) -> mob.location().position().distance(middle)));
    double stay = Math.max(getConfig().stayRadius, lure.radius() * getConfig().stayShare);
    int drawn = 0;
    for (LivingRef living : monsters) {
      if (drawn >= cap) {
        break;
      }
      if (!allowed(owner, lure, (MobRef) living)) {
        continue;
      }
      drawn++;
      if (living.location().position().distance(middle) > stay
          && ((MobRef) living).pathTo(lure.at(), getConfig().pathSpeed) && lure.pulled().add(living.uuid())) {
        announce(owner, lure, living);
      }
    }
  }

  /** Monsters only: never a boss, a claimed creature, or one the owner may not move where it stands. Checked once a cloud. */
  private boolean allowed(PlayerRef owner, Lure lure, MobRef mob) {
    return lure.verdicts().computeIfAbsent(mob.uuid(), (UUID ignored) -> !TargetRules.isBoss(mob)
        && !TargetRules.claimed(mob) && TargetRules.movable(owner, mob));
  }

  private void announce(PlayerRef owner, Lure lure, LivingRef living) {
    Loc at = living.location();
    cue(at, new FxCue(BrewingDeclarations.Cues.LURE_CLOUD, FxArgs.builder().color("color", lure.color()).flag("pull", true)
        .vector("to", lure.at().position()).integer("ticks", getConfig().pullTicks).build()), FxPriority.AMBIENT, FxKind.AESTHETIC,
        owner, (FxEmitter fallback) -> fallback.particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), 2, 0D, 1D, 0D, 0.2D, 0D)
            .sound(GROWL, 0.2F, 1.4F));
  }

  private record Splash(EntityRef cloud, Rgb color) {
  }

  private record Lure(UUID owner, int level, Loc at, long until, double radius, Rgb color, Map<UUID, Boolean> verdicts,
                      Set<UUID> pulled) {
    Lure(UUID owner, int level, Loc at, long until, double radius, Rgb color) {
      this(owner, level, at, until, radius, color, new ConcurrentHashMap<>(), ConcurrentHashMap.newKeySet());
    }
  }

  @ConfigDescription("A lingering potion you brewed draws monsters around it into its cloud while it lasts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from the cloud monsters are drawn at levels 1, 2 and 3, in blocks.", impact = "Higher values gather monsters from farther away.")
    double[] reachByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Most monsters drawn at once at levels 1, 2 and 3.", impact = "Higher values gather bigger groups.")
    int[] capByLevel = {12, 16, 24};
    @ConfigDoc(value = "How far above and below the cloud monsters are drawn from, in blocks.", impact = "Higher values reach monsters on other floors.")
    double reachHeight = 8D;
    @ConfigDoc(value = "Speed monsters walk toward the cloud, as a share of their normal pace.", impact = "Higher values draw them in faster.")
    double pathSpeed = 1.1D;
    @ConfigDoc(value = "Share of the cloud's radius a monster stands inside before it is left alone.", impact = "Higher values pack monsters tighter.")
    double stayShare = 0.5D;
    @ConfigDoc(value = "Least distance from the middle that counts as inside, in blocks.", impact = "Higher values stop monsters farther from the middle.")
    double stayRadius = 1.5D;
    @ConfigDoc(value = "Cloud life used when the platform cannot read it, in ticks.", impact = "Higher values lure longer on those platforms.")
    int cloudTicks = 600;
    @ConfigDoc(value = "Cloud radius used when the platform cannot read it, in blocks.", impact = "Higher values draw the cloud larger on those platforms.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "How long the thread to a newly drawn monster shows, in ticks.", impact = "Higher values leave the thread up longer.")
    int pullTicks = 10;
  }
}
