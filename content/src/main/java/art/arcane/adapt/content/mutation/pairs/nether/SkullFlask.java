package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Brewing, second ability: a wither skull thrown with a lingering potion in your off hand spends the
 * potion and bursts into a cloud of it where it hits.
 */
public final class SkullFlask extends PairAbility<SkullFlask.Config> {
  static final Id LINGERING_POTION = Id.minecraft("lingering_potion");
  private static final int PULSE_TICKS = 10;
  private static final Id FLASK_LAYER = LayerLook.declare(Id.adapt("nether/skull_flask"), LayerLook.item(LayerLook.Anchor.HEAD));
  private final Map<UUID, List<EffectInstance>> loaded = new ConcurrentHashMap<>();

  public SkullFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
    NetherSkullToss.onThrow(getClass().getName(), (PlayerRef player, Thrown skull) -> {
      if (getActiveLevel(player) <= 0) {
        return;
      }
      ItemRef flask = player.inventory().offHand();
      List<EffectInstance> effects = LINGERING_POTION.equals(flask.type()) ? effects(flask) : List.of();
      if (effects.isEmpty()) {
        return;
      }
      if (LayerPort.current().available()) {
        LayerPort.current().show(skull.entity(), LayerSpec.of(FLASK_LAYER).item(flask.copy()));
      }
      if (player.gameMode() != GameMode.CREATIVE) {
        flask.setAmount(flask.amount() - 1);
        player.inventory().setOffHand(flask);
      }
      loaded.put(skull.entity().uuid(), effects);
    });
    NetherSkullToss.onImpact(getClass().getName(), (NetherSkullToss.Impact impact) -> {
      if (loaded.containsKey(impact.skull().entity().uuid())) {
        fire(impact.thrower(), null, impact.at(), false, impact);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (e.isCancelled() || player == null || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef flask = player.inventory().offHand();
    if (!LINGERING_POTION.equals(flask.type())) {
      return;
    }
    List<EffectInstance> effects = effects(flask);
    if (effects.isEmpty()) {
      return;
    }
    if (player.gameMode() != GameMode.CREATIVE) {
      flask.setAmount(flask.amount() - 1);
      player.inventory().setOffHand(flask);
    }
    loaded.put(e.projectile().uuid(), effects);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (loaded.isEmpty() || !loaded.containsKey(e.projectile().uuid())) {
      return;
    }
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (player == null) {
      loaded.remove(e.projectile().uuid());
      return;
    }
    Loc at = e.hitEntity() != null ? e.hitEntity().location() : e.hitBlock() != null ? e.hitBlock().center()
        : e.projectile().location();
    fire(player, null, at, false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (!loaded.isEmpty()) {
      loaded.remove(e.entity().uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    NetherSkullToss.Impact impact = context(NetherSkullToss.Impact.class);
    List<EffectInstance> effects = impact != null ? loaded.remove(impact.skull().entity().uuid())
        : e == null ? null : loaded.remove(e.projectile().uuid());
    Loc center = use.at();
    if (effects == null || center == null) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    double share = byLevel(getConfig().durationShareByLevel, use.level());
    Set<UUID> dosed = new HashSet<>();
    if (impact != null && FieldPort.current().available()) {
      PlayerRef thrower = use.player();
      FieldSpec cloud = FieldSpec.builder(AdaptIds.EntityStyles.FIELD, radius)
          .shape(FieldSpec.Shape.CYLINDER, 1.5D)
          .lifetimeTicks(getConfig().cloudTicks)
          .owner(thrower)
          .args(FxArgs.builder().id("look", NetherDeclarations.Cues.SKULL_FLASK).build())
          .onEnter((Field field, EntityRef entered) -> {
            if (entered instanceof LivingRef living && !living.isDead() && dosed.add(living.uuid())) {
              dose(thrower, living, effects, share);
            }
          })
          .build();
      if (FieldPort.current().open(center, cloud).isPresent()) {
        return Outcome.INSTANT;
      }
    }
    pulse(use.player(), center, effects, radius, share, dosed, getConfig().cloudTicks);
    GearRigs.fence(this, center, radius, 0.7D, GearRigs.WITCH, Math.max(10, getConfig().cloudTicks), FxKind.FUNCTIONAL, use.player(),
        GearRigs.EVERYONE);
    GearRigs.halo(this, center.add(0D, 0.05D, 0D), Vec3.UP, radius * 0.3D, radius * 0.9D, Id.minecraft("purple_stained_glass"), 12, FxKind.FUNCTIONAL,
        use.player(), GearRigs.EVERYONE);
    fx(center.add(0D, 0.3D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
        .sound(Sounds.ENTITY_WITHER_SHOOT, 0.4F, 1.6F);
    return Outcome.INSTANT;
  }

  /** Gives {@code living} the flask's effects: the helpful ones to the thrower, the harmful ones to what it may hurt. */
  private void dose(PlayerRef thrower, LivingRef living, List<EffectInstance> effects, double share) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    boolean self = living.uuid().equals(thrower.uuid());
    for (EffectInstance effect : effects) {
      boolean harmful = registries.effectCategory(effect.type()) == EffectCategory.HARMFUL;
      if (harmful == self || (harmful && !canDamageTarget(thrower, living))) {
        continue;
      }
      int ticks = registries.isInstantEffect(effect.type()) ? 1 : Math.max(1, (int) Math.round(effect.durationTicks() * share));
      living.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
    }
  }

  private void pulse(PlayerRef thrower, Loc center, List<EffectInstance> effects, double radius, double share,
                     Set<UUID> dosed, int ticksLeft) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    for (EntityRef nearby : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(nearby instanceof LivingRef living) || living.isDead() || !dosed.add(living.uuid())
          || living.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      dose(thrower, living, effects, share);
    }
    if (ticksLeft > PULSE_TICKS) {
      AdaptApi.scheduler().runAt(center, () -> pulse(thrower, center, effects, radius, share, dosed, ticksLeft - PULSE_TICKS),
          PULSE_TICKS);
    }
  }

  private static List<EffectInstance> effects(ItemRef flask) {
    PotionContents contents = flask.potionContents().orElse(PotionContents.EMPTY);
    List<EffectInstance> effects = new ArrayList<>();
    if (contents.potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.potion()));
    }
    effects.addAll(contents.customEffects());
    return effects;
  }

  @ConfigDescription("A skull thrown with a lingering potion in the off hand bursts into a cloud of that potion.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the cloud in blocks, at levels 1, 2 and 3.", impact = "Higher values reach more of a crowd.")
    double[] radiusByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Share of the potion's effect length the cloud gives, at levels 1, 2 and 3.", impact = "Higher values give longer effects.")
    double[] durationShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long the cloud keeps dosing newcomers, in ticks.", impact = "Higher values catch more mobs walking in.")
    int cloudTicks = 60;
  }
}
