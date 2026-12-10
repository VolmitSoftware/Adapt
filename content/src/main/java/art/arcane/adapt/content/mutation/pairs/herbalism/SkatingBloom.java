package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Kinetics, third ability: skating past crops with Surface Skate grows them, a Growth Aura pulse
 * along your path paid from your food.
 */
public final class SkatingBloom extends PairAbility<SkatingBloom.Config> {
  private static final int FOOD_FLOOR = 10;
  private final Map<UUID, Long> lastPulse = new ConcurrentHashMap<>();

  public SkatingBloom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ice"));
    requires(KineticsSurfaceSkate.ID, HerbalismGrowthAura.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stepsByLevel, level), 1);
    statLore(v, byLevel(getConfig().radiusByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedBlock() || !player.isOnGround() || player.vehicle() != null || !skating(player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !usable() || HerbalismParts.level(KineticsSurfaceSkate.ID, player) <= 0
        || HerbalismParts.level(HerbalismGrowthAura.ID, player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = lastPulse.get(player.uuid());
    if (last != null && now - last < getConfig().pulseMillis) {
      return;
    }
    lastPulse.put(player.uuid(), now);
    PlayerProfile profile = AdaptApi.players().find(player).orElse(null);
    if (profile != null) {
      bloom(player, profile, e.to().world().blockAt(e.to()), level);
    }
  }

  /** Whether Surface Skate glides the player now: sprinting, or always while its control is set to armed. */
  private static boolean skating(PlayerRef player) {
    if (player.isSprinting()) {
      return true;
    }
    KineticsSurfaceSkate skate = PairAbility.owned(KineticsSurfaceSkate.ID, KineticsSurfaceSkate.class);
    return skate != null && skate.preference(player, KineticsSurfaceSkate.CONTROL) == KineticsSurfaceSkate.Control.ARMED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  private void bloom(PlayerRef player, PlayerProfile profile, BlockRef feet, int level) {
    int radius = byLevel(getConfig().radiusByLevel, level);
    int steps = byLevel(getConfig().stepsByLevel, level);
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        for (int dy = -1; dy <= 0; dy++) {
          BlockRef crop = feet.relative(dx, dy, dz);
          BlockStateRef state = crop.state();
          if (!HerbalismGrowables.isCrop(crop.type()) || state.age() < 0 || state.age() >= state.maxAge()) {
            continue;
          }
          if (!profile.consumeFood(getConfig().foodPerStep * steps, FOOD_FLOOR)) {
            return;
          }
          HerbalismParts.tick(this, player, crop, steps);
        }
      }
    }
  }

  @ConfigDescription("Crops you skate past grow a step, paid from your food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth steps each crop gains at levels 1, 2 and 3.", impact = "Higher values ripen crops faster.")
    int[] stepsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Reach around your path at levels 1, 2 and 3, in blocks.", impact = "Higher values grow wider rows.")
    int[] radiusByLevel = {1, 2, 3};
    @ConfigDoc(value = "Least time between pulses along the path, in milliseconds.", impact = "Lower values grow more per stretch skated.")
    long pulseMillis = 250L;
    @ConfigDoc(value = "Food each growth step costs.", impact = "Higher values make skating blooms hungrier.")
    double foodPerStep = 0.1D;
  }
}
