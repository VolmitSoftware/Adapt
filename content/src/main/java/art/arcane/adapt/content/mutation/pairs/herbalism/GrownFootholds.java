package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Agility, third ability: while you cling to a wall, the growth aura grows vines down the wall under
 * you, so you can slide back down the face you climbed. Each vine costs food.
 */
public final class GrownFootholds extends PairAbility<GrownFootholds.Config> {
  private static final Id VINE = Id.minecraft("vine");
  private static final BlockFace[] WALLS = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private static final double HANGING_SPEED = 0.15D;
  private final Set<UUID> grown = ConcurrentHashMap.newKeySet();

  public GrownFootholds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("vine"));
    requires(AgilityWallJump.ID, HerbalismGrowthAura.ID);
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().vinesByLevel, level), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> watch(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    grown.remove(e.player().uuid());
  }

  private void watch(PlayerRef player) {
    if (player.isOnGround()) {
      grown.remove(player.uuid());
      return;
    }
    if (grown.contains(player.uuid()) || getActiveLevel(player) <= 0 || !player.isSneaking()
        || Math.abs(player.velocity().y()) > HANGING_SPEED || wall(player) == null
        || HerbalismParts.level(AgilityWallJump.ID, player) <= 0 || HerbalismParts.level(HerbalismGrowthAura.ID, player) <= 0) {
      return;
    }
    grown.add(player.uuid());
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockFace wall = wall(player);
    if (wall == null) {
      return Outcome.MISSED;
    }
    String side = wall.name().toLowerCase(Locale.ROOT);
    BlockRef at = player.world().blockAt(player.location());
    int most = byLevel(getConfig().vinesByLevel, use.level());
    int placed = 0;
    for (int down = 0; down < most + 2 && placed < most; down++) {
      BlockRef spot = at.relative(0, -down, 0);
      if (!spot.isAir() || !spot.relative(wall).isSolid()) {
        if (down > 0) {
          break;
        }
        continue;
      }
      if (!HerbalismGrowthPulses.mayGrow(this, player, spot)
          || !HerbalismG3Parts.payFood(player, getConfig().foodPerVine, getConfig().foodFloor)) {
        break;
      }
      spot.setType(VINE, false);
      spot.setState(spot.state().with(side, "true"), false);
      placed++;
    }
    if (placed <= 0) {
      return Outcome.MISSED;
    }
    ExcavationFidelity.charge(player, HerbalismMotion.GROWN_FOOTHOLDS, use.level(), Map.of("slide", 0.15D), placed);
    HerbalismFidelity.cue(this, player.location(), "vine_drape", FxArgs.builder().integer("blocks", placed).vector("direction", player.location().direction()).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.HAPPY_VILLAGER, 6, 0, 1D, 0, 0.3D, 0.02D)
            .sound(Sounds.BLOCK_AZALEA_LEAVES_PLACE, 0.6F, 1.1F));
    return Outcome.INSTANT;
  }

  private static @Nullable BlockFace wall(PlayerRef player) {
    BlockRef at = player.world().blockAt(player.location());
    for (BlockFace face : WALLS) {
      if (at.relative(face).isSolid()) {
        return face;
      }
    }
    return null;
  }

  @ConfigDescription("While you cling to a wall, vines grow down it under you for food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most vine blocks grown under you per climb at levels 1, 2 and 3.", impact = "Higher values give you a longer way back down.")
    int[] vinesByLevel = {4, 6, 8};
    @ConfigDoc(value = "Food each vine block costs, as the growth aura charges.", impact = "Higher values make vines hungrier.")
    double foodPerVine = 0.25D;
    @ConfigDoc(value = "Food level the cost never takes you under.", impact = "Higher values keep more food in reserve.")
    int foodFloor = 6;
  }
}
