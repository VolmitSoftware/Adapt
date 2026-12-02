package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.fx.SigilRig;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rift leading Brewing, first ability: with a potion in your off hand, a pearl landing breaks it over the arrival.
 * Helpful effects land on you, nearby players and your pets; harmful ones on the mobs around you.
 */
public final class ArrivalSplash extends PairAbility<ArrivalSplash.Config> {
  private static final Id SPLASH_GLASS = Id.minecraft("magenta_stained_glass");
  private static final Id CUE = Id.adapt("rift/arrival_splash");

  private static final Set<Id> POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final int MAX_TARGETS = 16;
  private static final Rgb DARK_TINT = new Rgb(70, 20, 110);
  private static final Rgb HELP_TINT = new Rgb(190, 140, 255);

  public ArrivalSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftMoves.isPearl(e) || !POTIONS.contains(player.inventory().offHand().type())) {
      return;
    }
    RiftArrivals.afterArrival(e, (RiftArrivals.Arrival arrival) -> fire(player, null, player.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef potion = player.inventory().offHand();
    if (potion == null || potion.isEmpty() || !POTIONS.contains(potion.type())) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = effects(potion);
    Loc at = player.location();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    if (ThrownPort.current().available() && !effects.isEmpty()) {
      Loc from = RiftFidelity.hand(player);
      ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
          .spin(24D)
          .gravity(0.06D)
          .lifetimeTicks(40)
          .onHit((ThrownHit hit) -> {
            hit.thrown().remove();
            AdaptApi.scheduler().runEntity(player, () -> {
              if (player.isOnline()) {
                splash(player, effects, hit.at(), radius);
              }
            });
          })
          .build();
      if (ThrownPort.current().throwItem(player, potion.copyWithAmount(1), from, new Vec3(0D, -0.25D, 0D), spec)
          .isPresent()) {
        potion.setAmount(potion.amount() - 1);
        player.inventory().setOffHand(potion);
        return Outcome.INSTANT;
      }
    }
    if (splash(player, effects, at, radius) == 0) {
      return Outcome.MISSED;
    }
    potion.setAmount(potion.amount() - 1);
    player.inventory().setOffHand(potion);
    return Outcome.INSTANT;
  }

  /** Lands each effect on the allies or the mobs around {@code at}; how many landed. */
  private int splash(PlayerRef player, List<EffectInstance> effects, Loc at, double radius) {
    UUID owner = player.uuid();
    RegistryLookup registries = AdaptApi.platform().host().registries();
    List<LivingRef> allies = new ArrayList<>(List.of(player));
    allies.addAll(RiftArrivals.nearest(at, radius, MAX_TARGETS, LivingRef.class, (LivingRef living) ->
        !living.uuid().equals(owner) && (living instanceof PlayerRef || owner.equals(living.tameOwner()))));
    List<LivingRef> foes = RiftArrivals.nearest(at, radius, MAX_TARGETS, LivingRef.class, (LivingRef living) ->
        !(living instanceof PlayerRef) && !owner.equals(living.tameOwner()) && canPVE(player, living)
            && !isProtectedFriendly(player, living));
    int landed = 0;
    boolean helped = false;
    boolean harmed = false;
    for (EffectInstance effect : effects) {
      EffectCategory category = registries.effectCategory(effect.type());
      if (category == EffectCategory.HARMFUL) {
        for (LivingRef foe : foes) {
          landed += apply(foe, effect);
          harmed = true;
        }
      } else if (category == EffectCategory.BENEFICIAL) {
        for (LivingRef ally : allies) {
          landed += apply(ally, effect);
          helped = true;
        }
      } else {
        landed += apply(player, effect);
      }
    }
    if (landed == 0) {
      return 0;
    }
    if (harmed) {
      for (LivingRef foe : foes) {
        RiftFidelity.layer(foe, RiftFidelity.FADE_LAYER, 0, DARK_TINT, 40);
      }
    }
    if (helped) {
      for (LivingRef ally : allies) {
        RiftFidelity.layer(ally, RiftFidelity.SHELL_LAYER, 0, HELP_TINT, 30);
      }
    }
    cue(at.add(0D, 0.5D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.particle(Particles.SPLASH, 12, 0D, 0D, 0D, radius * 0.4D, 0.1D).sound(Sounds.BLOCK_GLASS_BREAK, 1F, 1.2F);
      SigilRig.ring(this, at, FxKind.AESTHETIC, player, SPLASH_GLASS, 16, 0.5D, radius, 12);
    });
    return landed;
  }

  private static List<EffectInstance> effects(ItemRef potion) {
    List<EffectInstance> effects = new ArrayList<>();
    Optional<PotionContents> contents = potion.potionContents();
    if (contents.isEmpty()) {
      return effects;
    }
    if (contents.get().potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.get().potion()));
    }
    effects.addAll(contents.get().customEffects());
    return effects;
  }

  private static int apply(LivingRef target, EffectInstance effect) {
    if (!target.isValid() || target.isDead()) {
      return 0;
    }
    AdaptApi.scheduler().runEntity(target, () -> target.addEffect(effect));
    return 1;
  }

  @ConfigDescription("With a potion in your off hand, a pearl landing splashes it over everything around the arrival.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Splash radius in blocks at levels 1, 2 and 3.", impact = "Higher values reach more allies and mobs.")
    double[] radiusByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
