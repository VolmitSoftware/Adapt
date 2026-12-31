package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDefaultCost;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kinetics leading Herbalism, third ability: sneak and right-click with a mace to crush a handful of produce into a
 * gust that throws you straight up and pushes nearby creatures back. The next landing takes no fall damage, and a
 * smash from it keeps its full height.
 */
public final class ThreshingWind extends PairAbility<ThreshingWind.Config> {
  static final Id CUE = Id.adapt("kinetics/threshing_wind");
  private static final Id GUST = Id.minecraft("entity.wind_charge.wind_burst");
  /** Vanilla gravity and air drag on a player's vertical speed each tick. */
  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;
  /** Share of a creature's ground speed it keeps each tick, from block slipperiness and air resistance. */
  private static final double GROUND_KEEP = 0.546D;
  private static final double PUSH_LIFT = 0.25D;

  public ThreshingWind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().costByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().launchHeightByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (!e.action().isRightClick() || e.hand() != Hand.MAIN_HAND || !p.isSneaking()
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0 || !free(p)) {
      return;
    }
    fire(p, null, p.location(), false, e);
  }

  /** Not riding, gliding or swimming. */
  private static boolean free(PlayerRef p) {
    return p.vehicle() == null && !p.isGliding() && !p.isSwimming() && !p.isInWater();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int cost = byLevel(getConfig().costByLevel, use.level());
    Map<Id, Integer> take = plan(p.inventory().contents(), produce(), seeds(), cost);
    if (take == null) {
      return Outcome.MISSED;
    }
    Id crop = take.keySet().iterator().next();
    ItemRef unit = AdaptApi.platform().host().items().create(crop, 1);
    AbilityDefaultCost remove = () -> {
      for (Map.Entry<Id, Integer> entry : take.entrySet()) {
        if (p.inventory().removeItem(entry.getKey(), entry.getValue()) < entry.getValue()) {
          return false;
        }
      }
      return true;
    };
    if (!payItemCost(p, "produce", unit, cost, remove)) {
      return Outcome.MISSED;
    }
    Vec3 velocity = p.velocity();
    p.setVelocity(new Vec3(velocity.x(), launchSpeed(byLevel(getConfig().launchHeightByLevel, use.level())), velocity.z()));
    FallGuard.arm(p, this, getConfig().waiverWindowMillis, true);
    push(p);
    chaff(p, crop);
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /**
   * What to take for a launch of {@code cost}: whole produce first, then seeds at two to a point, in inventory order;
   * null when the inventory holds too little. The first key is the crop the chaff shows.
   */
  static @Nullable Map<Id, Integer> plan(List<ItemRef> items, List<Id> produce, List<Id> seeds, int cost) {
    Map<Id, Integer> held = new LinkedHashMap<>();
    for (ItemRef item : items) {
      if (item != null && !item.isEmpty() && (produce.contains(item.type()) || seeds.contains(item.type()))) {
        held.merge(item.type(), item.amount(), Integer::sum);
      }
    }
    Map<Id, Integer> take = new LinkedHashMap<>();
    int halves = cost * 2;
    for (int pass = 0; pass < 2 && halves > 0; pass++) {
      List<Id> kind = pass == 0 ? produce : seeds;
      int perItem = pass == 0 ? 2 : 1;
      for (Map.Entry<Id, Integer> entry : held.entrySet()) {
        if (halves <= 0 || !kind.contains(entry.getKey())) {
          continue;
        }
        int count = Math.min(entry.getValue(), (halves + perItem - 1) / perItem);
        take.put(entry.getKey(), count);
        halves -= count * perItem;
      }
    }
    return halves > 0 ? null : take;
  }

  /** The upward speed that lifts a player {@code blocks} high under vanilla gravity and drag. */
  static double launchSpeed(double blocks) {
    double low = 0D;
    double high = 4D;
    for (int step = 0; step < 40; step++) {
      double mid = (low + high) * 0.5D;
      if (apex(mid) < blocks) {
        low = mid;
      } else {
        high = mid;
      }
    }
    return high;
  }

  /** How high a player starting up at {@code speed} rises. */
  static double apex(double speed) {
    double y = 0D;
    double v = speed;
    while (v > 0D) {
      y += v;
      v = (v - GRAVITY) * DRAG;
    }
    return y;
  }

  /** Throws creatures in reach back from the player as a wind charge would; never pets, golems or mounts of others. */
  private void push(PlayerRef p) {
    Loc at = p.location();
    double speed = getConfig().pushBlocks * (1D - GROUND_KEEP);
    for (LivingRef foe : KineticsKit.foes(this, p, at, getConfig().pushRadius, KineticsKit.MAX_CREATURES)) {
      if (!(foe instanceof PlayerRef) && !TargetRules.movable(p, foe)) {
        continue;
      }
      Vec3 away = foe.location().position().subtract(at.position()).withY(0D);
      Vec3 direction = away.lengthSquared() < 1.0E-6D ? Vec3.fromRotation(at.yaw(), 0F) : away.normalize();
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (foe.isValid() && !foe.isDead()) {
          foe.setVelocity(direction.multiply(speed).add(0D, PUSH_LIFT, 0D));
        }
      });
    }
  }

  /** Husks of the spent crop spiral up round the player's feet on a dry rushing gust. */
  private void chaff(PlayerRef p, Id crop) {
    Loc feet = p.location();
    ItemRef husk = AdaptApi.platform().host().items().create(crop, 1);
    cue(feet, new FxCue(CUE, KineticsKit.args(this).id("crop", crop).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(husk), 10, 0D, 0.4D, 0D, 0.5D, 0.12D)
            .particle(Particles.CLOUD, 3, 0D, 0.1D, 0D, 0.4D, 0.02D)
            .sound(GUST, 0.8F, 0.8F));
  }

  private List<Id> produce() {
    return ids(getConfig().produce);
  }

  private List<Id> seeds() {
    return ids(getConfig().seeds);
  }

  private static List<Id> ids(List<String> names) {
    List<Id> ids = new ArrayList<>(names.size());
    for (String name : names) {
      Id id = Id.tryParse(name);
      if (id != null) {
        ids.add(id);
      }
    }
    return ids;
  }

  @ConfigDescription("Sneak and right-click with a mace to crush produce into a gust that throws you straight up and pushes creatures back; the next landing takes no fall damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Produce spent per launch at levels 1, 2 and 3; seeds count as half.", impact = "Higher values cost more of the harvest per launch.")
    int[] costByLevel = {8, 6, 4};
    @ConfigDoc(value = "How high the gust throws you at levels 1, 2 and 3, in blocks.", impact = "Higher values give taller smashes.")
    double[] launchHeightByLevel = {7D, 9D, 11D};
    @ConfigDoc(value = "Reach of the gust's push around you, in blocks.", impact = "Higher values push creatures from farther away.")
    double pushRadius = 3D;
    @ConfigDoc(value = "About how far the gust pushes a creature along the ground, in blocks.", impact = "Higher values clear more room.")
    double pushBlocks = 3D;
    @ConfigDoc(value = "Time after the launch in which your landing takes no fall damage, in milliseconds.", impact = "Higher values cover longer falls.")
    long waiverWindowMillis = 8_000L;
    @ConfigDoc(value = "Items that count as one point of produce.", impact = "Add crop item ids to spend them too.")
    List<String> produce = new ArrayList<>(List.of("minecraft:wheat", "minecraft:carrot", "minecraft:potato",
        "minecraft:beetroot", "minecraft:melon_slice", "minecraft:sweet_berries", "minecraft:nether_wart"));
    @ConfigDoc(value = "Items that count as half a point of produce.", impact = "Add seed item ids to spend them too.")
    List<String> seeds = new ArrayList<>(List.of("minecraft:wheat_seeds", "minecraft:beetroot_seeds",
        "minecraft:melon_seeds", "minecraft:pumpkin_seeds", "minecraft:torchflower_seeds", "minecraft:pitcher_pod"));

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_500L, 2_000L};
    }
  }
}
