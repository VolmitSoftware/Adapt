package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Brewing, third ability: a Shockwave Clap blows a lingering potion cloud, or the player's last harmful
 * splash potion, forward, and the creatures it throws carry its lasting harmful effects.
 */
public final class GustDose extends ClapAbility<GustDose.Config> {
  private static final int BLOW_STEPS = 6;
  private static final Id CLOUD = Id.minecraft("area_effect_cloud");
  private static final Set<Id> INSTANT = Set.of(Id.minecraft("instant_damage"), Id.minecraft("instant_health"));
  private static final Map<String, String> POTION_EFFECTS = Map.of("swiftness", "speed", "leaping", "jump_boost",
      "healing", "instant_health", "harming", "instant_damage", "slowness", "slowness");
  private final Map<UUID, List<EffectInstance>> clouds = new ConcurrentHashMap<>();
  private final Map<UUID, Blown> blown = new ConcurrentHashMap<>();
  private final Map<UUID, Splash> splashes = playerState();

  public GustDose(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().effectTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PotionContents contents = e.item() == null ? null : e.item().potionContents().orElse(null);
    if (e.cloud() != null && contents != null) {
      clouds.put(e.cloud().uuid(), effects(contents.potion(), contents.customEffects()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    clouds.putIfAbsent(e.cloud().uuid(), effects(e.basePotion(), e.customEffects()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    List<EffectInstance> dose = new ArrayList<>();
    for (EffectInstance effect : e.effects()) {
      if (dosable(effect)) {
        dose.add(effect);
      }
    }
    if (!dose.isEmpty()) {
      splashes.put(thrower.uuid(), new Splash(dose, e.potion().location(), System.currentTimeMillis()));
    }
  }

  /** A harmful, lasting effect: instant effects would repeat the potion's whole hit, and buffs only help mobs. */
  static boolean dosable(EffectInstance effect) {
    return !ChronosOvertime.BENEFICIAL.contains(effect.type()) && !INSTANT.contains(effect.type());
  }

  /** The effects a cloud of {@code potion} with {@code custom} effects gives. */
  static List<EffectInstance> effects(Id potion, List<EffectInstance> custom) {
    List<EffectInstance> effects = new ArrayList<>(custom);
    if (potion != null && !"water".equals(potion.path()) && !"awkward".equals(potion.path())) {
      String name = potion.path().replace("long_", "").replace("strong_", "");
      int amplifier = potion.path().startsWith("strong_") ? 1 : 0;
      effects.add(EffectInstance.of(Id.minecraft(POTION_EFFECTS.getOrDefault(name, name)), 1, amplifier));
    }
    return effects;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc origin = player.location();
    Vec3 look = origin.direction().normalize();
    double range = getConfig().range;
    EntityRef cloud = null;
    for (EntityRef entity : origin.world().entitiesIn(Box.around(origin.position(), range, range, range),
        (EntityRef candidate) -> CLOUD.equals(candidate.type()))) {
      Vec3 to = entity.location().position().subtract(origin.position());
      if (to.lengthSquared() < 1.0E-4D || look.dot(to.normalize()) >= getConfig().coneDot || to.lengthSquared() < 4D) {
        cloud = entity;
        break;
      }
    }
    Vec3 flat = UnarmedKit.flatLook(player);
    int ticks = byLevel(getConfig().effectTicksByLevel, use.level());
    if (cloud != null) {
      blowCloud(player, cloud, flat);
      blown.put(player.uuid(), new Blown(clouds.getOrDefault(cloud.uuid(), List.of()), ticks));
    } else {
      Splash splash = splashes.get(player.uuid());
      if (splash == null || System.currentTimeMillis() - splash.atMillis() > getConfig().splashWindowMillis
          || !splash.at().sameWorld(origin) || splash.at().distance(origin) > range + 2D) {
        return Outcome.MISSED;
      }
      splashes.remove(player.uuid());
      gust(player, splash.at(), flat, splash.effects());
      blown.put(player.uuid(), new Blown(splash.effects(), ticks));
    }
    release(player, 0D);
    return Outcome.INSTANT;
  }

  private void blowCloud(PlayerRef player, EntityRef cloud, Vec3 flat) {
    if (UnarmedFx.registered()) {
      Vec3 step = flat.multiply(getConfig().blowBlocks / BLOW_STEPS);
      for (int tick = 0; tick < BLOW_STEPS; tick++) {
        AdaptApi.scheduler().runEntity(cloud, () -> cloud.teleport(cloud.location().add(step), TeleportCause.PLUGIN), tick + 1L);
      }
      gust(player, cloud.location(), flat, clouds.getOrDefault(cloud.uuid(), List.of()));
    } else {
      cloud.teleport(cloud.location().add(flat.multiply(getConfig().blowBlocks)), TeleportCause.PLUGIN);
    }
  }

  /** The push of air at {@code at}, tinted the colour of the potion it carries; plain viewers see that potion's swirl. */
  private void gust(PlayerRef player, Loc at, Vec3 flat, List<EffectInstance> effects) {
    Rgb tint = BrewFx.color(effects);
    UnarmedFx.cue(this, at, UnarmedDeclarations.cue("gust"), UnarmedFx.facing(FxArgs.builder(), flat, 90D)
        .color("tint", tint).build(), player, (FxEmitter fx) -> fx.particle(BrewFx.swirl(tint), 6, flat.x() * 0.3D, 0.4D,
        flat.z() * 0.3D, 0.2D, 0.1D));
  }

  @Override
  protected void pushed(PlayerRef player, List<LivingRef> hits) {
    Blown dose = blown.remove(player.uuid());
    if (dose == null) {
      return;
    }
    for (LivingRef hit : hits) {
      for (EffectInstance effect : dose.effects()) {
        if (dosable(effect)) {
          hit.addEffect(EffectInstance.of(effect.type(), dose.ticks(), effect.amplifier()));
        }
      }
    }
  }

  private record Blown(List<EffectInstance> effects, int ticks) {
  }

  /** The dosable effects of the player's last splash potion, where and when it broke. */
  private record Splash(List<EffectInstance> effects, Loc at, long atMillis) {
  }

  @ConfigDescription("A Shockwave Clap blows your last harmful splash potion or a lingering cloud forward, and thrown creatures carry its lasting effect.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Ticks of the potion's effect thrown creatures carry at levels 1, 2 and 3.", impact = "Higher values keep the dose on longer.")
    int[] effectTicksByLevel = {100, 160, 240};
    @ConfigDoc(value = "Blocks the clap blows the cloud forward.", impact = "Higher values push the cloud farther.")
    double blowBlocks = 4D;
    @ConfigDoc(value = "How long a splash potion you threw stays ready for the clap, in milliseconds.", impact = "Higher values give more time between the throw and the clap.")
    long splashWindowMillis = 8_000L;
  }
}
