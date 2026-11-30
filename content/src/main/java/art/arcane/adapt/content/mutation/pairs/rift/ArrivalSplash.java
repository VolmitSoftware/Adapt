package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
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
  private static final Set<Id> POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final int MAX_TARGETS = 16;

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
    UUID owner = player.uuid();
    RegistryLookup registries = AdaptApi.platform().host().registries();
    List<LivingRef> allies = new ArrayList<>(List.of(player));
    allies.addAll(RiftArrivals.nearest(at, radius, MAX_TARGETS, LivingRef.class, (LivingRef living) ->
        !living.uuid().equals(owner) && (living instanceof PlayerRef || owner.equals(living.tameOwner()))));
    List<LivingRef> foes = RiftArrivals.nearest(at, radius, MAX_TARGETS, LivingRef.class, (LivingRef living) ->
        !(living instanceof PlayerRef) && !owner.equals(living.tameOwner()) && canPVE(player, living)
            && !isProtectedFriendly(player, living));
    int landed = 0;
    for (EffectInstance effect : effects) {
      EffectCategory category = registries.effectCategory(effect.type());
      if (category == EffectCategory.HARMFUL) {
        for (LivingRef foe : foes) {
          landed += apply(foe, effect);
        }
      } else if (category == EffectCategory.BENEFICIAL) {
        for (LivingRef ally : allies) {
          landed += apply(ally, effect);
        }
      } else {
        landed += apply(player, effect);
      }
    }
    if (landed == 0) {
      return Outcome.MISSED;
    }
    potion.setAmount(potion.amount() - 1);
    player.inventory().setOffHand(potion);
    fx(at.add(0D, 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .particle(Particles.SPLASH, 24, 0D, 0D, 0D, radius * 0.4D, 0.1D)
        .ring(Particles.WITCH, radius, 16, 0.1D)
        .sound(Sounds.BLOCK_GLASS_BREAK, 1F, 1.2F);
    return Outcome.INSTANT;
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
