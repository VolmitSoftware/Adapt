package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Brewing, third ability: a splash potion you brewed bursts into a raincloud. The people in it count
 * as standing in rain, and the potion's lasting effects fall again, harmful on what you may hurt, helpful on you and
 * your allies.
 */
public final class Cloudburst extends PairAbility<Cloudburst.Config> {
  private static final Id RAIN_SOUND = Id.minecraft("weather.rain");
  private final Map<UUID, Cloud> clouds = new ConcurrentHashMap<>();

  public Cloudburst(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  /** One owner's cloud: where it hangs, until when, and what falls from it. */
  private static final class Cloud {
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final long until;
    private final List<EffectInstance> lasting;
    private final Rgb color;
    private TaskHandle task;

    private Cloud(PlayerRef owner, Loc center, double radius, long until, List<EffectInstance> lasting, Rgb color) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.until = until;
      this.lasting = lasting;
      this.color = color;
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public void unregister() {
    for (Cloud cloud : clouds.values()) {
      end(cloud);
    }
    clouds.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PotionSplashEvent e) {
    if (!(e.potion().shooter() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    ItemRef item = e.item().isEmpty() ? e.potion().item() : e.item();
    if (e.effects().isEmpty() || Brews.brewerThrew(e.potion(), item) == null) {
      return;
    }
    fire(thrower, null, e.potion().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent splash = context(PotionSplashEvent.class);
    if (splash == null || splash.effects().isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    Config config = getConfig();
    List<EffectInstance> lasting = new ArrayList<>();
    for (EffectInstance effect : splash.effects()) {
      if (!Brews.instant(effect.type()) && !effect.isInfinite()) {
        lasting.add(effect);
      }
    }
    Cloud cloud = new Cloud(owner, splash.potion().location(), byLevel(config.radiusByLevel, use.level()),
        System.currentTimeMillis() + byLevel(config.durationMillisByLevel, use.level()), lasting,
        BrewFx.color(splash.effects()));
    Cloud old = clouds.put(owner.uuid(), cloud);
    if (old != null) {
      end(old);
    }
    SeaborneWet.squallAt(owner.uuid(), cloud.center, cloud.radius, cloud.until,
        (PlayerRef standing) -> standing.uuid().equals(owner.uuid()) || TargetRules.isAlly(owner, standing));
    cloud.task = AdaptApi.scheduler().repeatAt(cloud.center, () -> pulse(cloud), config.pulseTicks, config.pulseTicks);
    HudStatus.cooldown(owner, this, cooldownMillis(use.level()));
    show(cloud);
    return Outcome.QUIET;
  }

  private void pulse(Cloud cloud) {
    if (System.currentTimeMillis() >= cloud.until || !cloud.owner.isOnline() || clouds.get(cloud.owner.uuid()) != cloud) {
      end(cloud);
      clouds.remove(cloud.owner.uuid(), cloud);
      return;
    }
    List<LivingRef> inside = new ArrayList<>(SeaborneKit.around(cloud.owner, cloud.center, cloud.radius));
    inside.addFirst(cloud.owner);
    for (LivingRef living : inside) {
      if (living.location().sameWorld(cloud.center) && living.location().distance(cloud.center) <= cloud.radius) {
        fall(cloud, living);
      }
    }
    show(cloud);
  }

  /** One round of the cloud's potion on {@code living}: harmful on what the owner may hurt, helpful on their allies. */
  private void fall(Cloud cloud, LivingRef living) {
    PlayerRef owner = cloud.owner;
    boolean ally = TargetRules.isAlly(owner, living);
    boolean foe = !ally && SeaborneKit.strikeable(owner, living) && TargetRules.harmable(this, owner, living)
        && (living instanceof PlayerRef || WitchsShelf.hostile(living));
    if (!ally && !foe) {
      return;
    }
    List<EffectInstance> given = new ArrayList<>();
    for (EffectInstance effect : cloud.lasting) {
      if (Brews.harmful(effect.type()) == foe) {
        given.add(Brews.stretched(effect, getConfig().reapplyShare));
      }
    }
    if (given.isEmpty()) {
      return;
    }
    boolean credit = foe && !Mutations.farmed(owner, living);
    AdaptApi.scheduler().runEntity(living, () -> {
      for (EffectInstance effect : given) {
        Brews.give(living, effect);
        if (credit) {
          EffectOwners.record(living, effect.type(), owner.uuid(), 1);
        }
      }
      if (credit) {
        BrewHits.record(owner, living, given);
      }
    });
  }

  private void end(Cloud cloud) {
    if (cloud.task != null) {
      cloud.task.cancel();
    }
    SeaborneWet.forget(cloud.owner.uuid());
  }

  private void show(Cloud cloud) {
    Rgb color = cloud.color;
    Fx.cue(this, cloud.center, new FxCue(SeaborneDeclarations.Cues.CLOUDBURST, FxArgs.builder()
            .color("color", color).number("radius", cloud.radius).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        cloud.owner, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 1.2F), 16, cloud.radius * 0.4D, 0.3D, cloud.radius * 0.4D, 0D, 0D)
            .sound(RAIN_SOUND, 0.4F, 1.1F));
  }

  @ConfigDescription("A splash potion you brewed bursts into a raincloud: you and your allies in it count as standing in rain, and the potion's lasting effects fall again, harmful ones on your enemies, helpful ones on you, your allies and your pets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the cloud in blocks at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] radiusByLevel = {5D, 6D, 8D};
    @ConfigDoc(value = "Milliseconds the cloud stays at levels 1, 2 and 3.", impact = "Higher values keep the rain longer.")
    long[] durationMillisByLevel = {20_000L, 30_000L, 45_000L};
    @ConfigDoc(value = "Ticks between rounds of the potion falling again.", impact = "Lower values re-apply effects more often.")
    int pulseTicks = 60;
    @ConfigDoc(value = "Share of each effect's duration a round gives; instant effects are never re-applied.", impact = "Higher values make each round last longer.")
    double reapplyShare = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
