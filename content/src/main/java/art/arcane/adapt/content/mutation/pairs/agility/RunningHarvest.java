package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Herbalism, first ability: sprinting through a field with a hoe in either hand harvests and replants
 * the grown crops along your path, the drops going to your inventory, without breaking your stride.
 */
public final class RunningHarvest extends PairAbility<RunningHarvest.Config> {
  private static final Id CUE_SPROUT = Id.adapt("agility/harvest_sprout");
  private static final Id CUE_SWEEP = Id.adapt("agility/harvest_sweep");
  private final Map<UUID, Integer> harvested = playerState();

  public RunningHarvest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_hoe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().cropsByLevel, level)), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting()) {
      if (!harvested.isEmpty()) {
        harvested.remove(player.uuid());
      }
      return;
    }
    if (!e.changedBlock() || hoe(player) == null) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || harvested.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().cropsByLevel, level)) {
      return;
    }
    BlockRef crop = player.world().blockAt(player.location());
    if (ripe(crop.state()) || ripeBeside(player, level)) {
      fire(player, null, crop.center(), Mutations.farmedHarvest(crop));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef hoe = hoe(player);
    if (hoe == null) {
      return Outcome.MISSED;
    }
    int cap = byLevel(getConfig().cropsByLevel, use.level());
    int reaped = 0;
    for (BlockRef crop : path(player, use.level())) {
      if (harvested.getOrDefault(player.uuid(), 0) >= cap) {
        break;
      }
      if (!ripe(crop.state()) || Mutations.farmedHarvest(crop) || getActiveBlockBreakLevel(player, crop.location()) <= 0) {
        continue;
      }
      List<ItemRef> drops = HerbalismHarvest.pick(this, player, crop, hoe);
      if (drops == null) {
        continue;
      }
      for (ItemRef drop : drops) {
        if (FlyInPort.current().available()) {
          FlyInPort.current().fly(drop, crop.center(), player, FlyInSpec.SINGLE);
        }
        for (ItemRef left : player.inventory().addItem(drop)) {
          player.world().dropItem(player.location().position(), left);
        }
      }
      harvested.merge(player.uuid(), 1, Integer::sum);
      reaped++;
      cue(crop.center(), AgilityMoves.cue(CUE_SPROUT, this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.HAPPY_VILLAGER, 2, 0.3D));
    }
    if (reaped == 0) {
      return Outcome.MISSED;
    }
    cue(player.location(), AgilityMoves.cue(CUE_SWEEP, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.BLOCK_CROP_BREAK, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  private boolean ripeBeside(PlayerRef player, int level) {
    for (BlockRef crop : path(player, level)) {
      if (ripe(crop.state())) {
        return true;
      }
    }
    return false;
  }

  /** The crop blocks across the player's path: the one they stand in, and its neighbours across a wide path. */
  private BlockRef[] path(PlayerRef player, int level) {
    BlockRef feet = player.world().blockAt(player.location());
    if (byLevel(getConfig().widthByLevel, level) <= 1) {
      return new BlockRef[]{feet};
    }
    Vec3 look = player.location().direction().withY(0D);
    boolean alongX = Math.abs(look.x()) >= Math.abs(look.z());
    return alongX ? new BlockRef[]{feet, feet.relative(0, 0, 1), feet.relative(0, 0, -1)}
        : new BlockRef[]{feet, feet.relative(1, 0, 0), feet.relative(-1, 0, 0)};
  }

  private static boolean ripe(BlockStateRef state) {
    return HerbalismGrowables.isCrop(state.type()) && HerbalismHarvest.isMature(state.type(), state);
  }

  private static ItemRef hoe(PlayerRef player) {
    if (ItemKinds.isHoe(player.inventory().mainHand())) {
      return player.inventory().mainHand();
    }
    return ItemKinds.isHoe(player.inventory().offHand()) ? player.inventory().offHand() : null;
  }

  @ConfigDescription("Sprinting through a field with a hoe harvests and replants the grown crops on your path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the harvested path at levels 1, 2 and 3, in blocks.", impact = "Higher values reap wider rows.")
    int[] widthByLevel = {1, 1, 3};
    @ConfigDoc(value = "Crops one sprint reaps at levels 1, 2 and 3.", impact = "Higher values reap longer runs.")
    int[] cropsByLevel = {8, 16, 24};
  }
}
