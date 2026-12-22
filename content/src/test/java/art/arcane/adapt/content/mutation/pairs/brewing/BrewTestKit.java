package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestPlatform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Potions, effect categories and stand owners the brewing ability tests share. */
final class BrewTestKit {
  static final Id SPEED = Id.minecraft("speed");
  static final Id STRENGTH = Id.minecraft("strength");
  static final Id REGENERATION = Id.minecraft("regeneration");
  static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  static final Id POISON = Id.minecraft("poison");
  static final Id WEAKNESS = Id.minecraft("weakness");
  static final Id SLOWNESS = Id.minecraft("slowness");
  static final Id NIGHT_VISION = Id.minecraft("night_vision");
  static final Id INVISIBILITY = Id.minecraft("invisibility");
  static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  static final Id HASTE = Id.minecraft("haste");
  static final Id BLINDNESS = Id.minecraft("blindness");
  static final Id DARKNESS = Id.minecraft("darkness");
  static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  static final Id RESISTANCE = Id.minecraft("resistance");
  static final Id WATER_BREATHING = Id.minecraft("water_breathing");
  static final Id WITHER = Id.minecraft("wither");
  static final Id MINING_FATIGUE = Id.minecraft("mining_fatigue");
  static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");

  private BrewTestKit() {
  }

  /**
   * Gives the fake registries the vanilla potions the tests brew, with their vanilla durations, and the effect
   * categories.
   */
  static void registries(TestPlatform platform) {
    category(platform, EffectCategory.BENEFICIAL, false, SPEED, STRENGTH, REGENERATION, NIGHT_VISION, INVISIBILITY,
        JUMP_BOOST, FIRE_RESISTANCE, HASTE, SLOW_FALLING, RESISTANCE, WATER_BREATHING, DOLPHINS_GRACE);
    category(platform, EffectCategory.HARMFUL, false, POISON, WEAKNESS, SLOWNESS, BLINDNESS, DARKNESS, WITHER,
        MINING_FATIGUE);
    platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(SPEED, 3600, 0));
    platform.host().potion(Id.minecraft("strength"), EffectInstance.of(STRENGTH, 3600, 0));
    platform.host().potion(Id.minecraft("regeneration"), EffectInstance.of(REGENERATION, 900, 0));
    platform.host().potion(Id.minecraft("healing"), EffectInstance.of(INSTANT_HEALTH, 1, 0));
    platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
    platform.host().potion(Id.minecraft("weakness"), EffectInstance.of(WEAKNESS, 1800, 0));
    platform.host().potion(Id.minecraft("slowness"), EffectInstance.of(SLOWNESS, 1800, 0));
    platform.host().potion(Id.minecraft("night_vision"), EffectInstance.of(NIGHT_VISION, 3600, 0));
    platform.host().potion(Id.minecraft("invisibility"), EffectInstance.of(INVISIBILITY, 3600, 0));
    platform.host().potion(Id.minecraft("leaping"), EffectInstance.of(JUMP_BOOST, 3600, 0));
    platform.host().potion(Id.minecraft("fire_resistance"), EffectInstance.of(FIRE_RESISTANCE, 3600, 0));
    platform.host().potion(Id.minecraft("slow_falling"), EffectInstance.of(SLOW_FALLING, 1800, 0));
    platform.host().potion(Id.minecraft("water_breathing"), EffectInstance.of(WATER_BREATHING, 3600, 0));
  }

  /** A potion of the vanilla base {@code potion} in {@code type} bottles, brewed by {@code brewer}. */
  /** Every cue named {@code cue} sent from now on, as it is sent. */
  static List<AdaptEffectEvent> cues(SignatureBench bench, Id cue) {
    List<AdaptEffectEvent> seen = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && cue.equals(event.cue())) {
        seen.add(event);
      }
    });
    return seen;
  }

  static ItemRef brewed(PlayerRef brewer, Potions.Type type, String potion) {
    ItemRef item = Potions.vanilla(type, Id.minecraft(potion));
    Brews.stamp(item, brewer.uuid());
    return item;
  }

  /** A potion of {@code type} bottles giving {@code effects}, brewed by {@code brewer}. */
  static ItemRef brewed(PlayerRef brewer, Potions.Type type, EffectInstance... effects) {
    Potions.Builder builder = Potions.of(type);
    for (EffectInstance effect : effects) {
      builder.addEffect(effect);
    }
    ItemRef item = builder.build();
    Brews.stamp(item, brewer.uuid());
    return item;
  }

  /** {@code player} drinks {@code potion}. */
  static PlayerItemConsumeEvent drink(SignatureBench bench, ItemRef potion) {
    return bench.adapt.post(new PlayerItemConsumeEvent(bench.player, potion, Hand.MAIN_HAND, null));
  }

  /** The bench player's thrown {@code potion} breaks at {@code at}, reaching each of {@code hit} in full. */
  static PotionSplashEvent splash(SignatureBench bench, ItemRef potion, Loc at, LivingRef... hit) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), at);
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    return bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
  }

  /** A wolf the bench player tamed, standing at {@code x} on the bench row. */
  static FakeLiving pet(SignatureBench bench, double x) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return bench.world.add(wolf);
  }

  /** Runs {@code action} where players may not hurt each other. */
  static void withoutPvp(Runnable action) {
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      action.run();
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
  }

  private static final class NoPvp implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }

  private static void category(TestPlatform platform, EffectCategory category, boolean instant, Id... effects) {
    for (Id effect : effects) {
      platform.host().effect(effect, category, instant);
    }
  }

  /** Block owners and placements kept in memory; install before the bench starts, uninstall after it closes. */
  static final class Owners implements WorldDataPort {
    private final Map<BlockRef, UUID> owners = new ConcurrentHashMap<>();
    private final Map<BlockRef, Placement> placements = new ConcurrentHashMap<>();

    static Owners install() {
      Owners owners = new Owners();
      AdaptPorts.install(WorldDataPort.class, owners);
      return owners;
    }

    static void uninstall() {
      AdaptPorts.uninstall(WorldDataPort.class);
    }

    @Override
    public double reportEarnings(BlockRef block) {
      return 1D;
    }

    @Override
    public double getEarningsMultiplier(BlockRef block) {
      return 1D;
    }

    @Override
    public Placement placement(BlockRef block) {
      return placements.get(block);
    }

    @Override
    public void setPlacement(BlockRef block, Placement placement) {
      if (placement == null) {
        placements.remove(block);
      } else {
        placements.put(block, placement);
      }
    }

    @Override
    public void clearPlacement(BlockRef block) {
      placements.remove(block);
    }

    @Override
    public UUID blockOwner(BlockRef block) {
      return owners.get(block);
    }

    @Override
    public void setBlockOwner(BlockRef block, UUID owner) {
      if (owner == null) {
        owners.remove(block);
      } else {
        owners.put(block, owner);
      }
    }
  }
}
