package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Seaborne leading Excavation, first ability: a Hydro Jet into the seabed bores through soft ground into your pack. */
public final class SeabedBore extends PairAbility<SeabedBore.Config> {
  private static final Id AIR = Id.minecraft("air");
  private static final Set<Id> SOFT = Set.of(Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"),
      Id.minecraft("clay"), Id.minecraft("mud"));

  public SeabedBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    SeaborneKit.followJet(player, getConfig().watchTicks, (int tick) -> {
      BlockRef ahead = player.world().blockAt(player.location().add(heading.multiply(getConfig().reach)).add(0D, 0.5D, 0D));
      if (!SOFT.contains(ahead.type())) {
        return true;
      }
      fire(player, null, ahead.center(), Mutations.farmed(ahead), heading);
      return false;
    });
  }

  /** The bore as a staged wave along the jet's path, each block breaking in turn as the swimmer passes. */
  private Outcome wave(PlayerRef player, ItemRef tool, Loc start, Vec3 heading, int most) {
    List<BlockRef> path = new ArrayList<>();
    for (int step = 0; step <= most * 2 && path.size() < most; step++) {
      BlockRef block = player.world().blockAt(start.add(heading.multiply(step * 0.5D)));
      if (!SOFT.contains(block.type()) || path.contains(block)) {
        continue;
      }
      if (getActiveBlockBreakLevel(player, block.location()) <= 0) {
        break;
      }
      path.add(block);
    }
    if (path.isEmpty()) {
      return Outcome.MISSED;
    }
    BreakWaveSpec spec = new BreakWaveSpec(1, 2, (BlockRef block) -> {
      if (!SOFT.contains(block.type())) {
        return;
      }
      for (ItemRef drop : block.drops(tool, player)) {
        SeaborneKit.flyTo(player, drop.copy(), block.center());
        for (ItemRef left : player.inventory().addItem(drop)) {
          player.world().dropItem(player.location().position(), left);
        }
      }
      block.setType(AIR, true);
    }, null);
    return BreakWavePort.current().start(player, path, spec) ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Override
  public Outcome run(BlockUse use) {
    Vec3 heading = context(Vec3.class);
    Loc start = use.at();
    if (heading == null || start == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef tool = player.inventory().mainHand();
    if (BreakWavePort.current().available()) {
      return wave(player, tool, start, heading, byLevel(getConfig().blocksByLevel, use.level()));
    }
    int bored = 0;
    int most = byLevel(getConfig().blocksByLevel, use.level());
    for (int step = 0; step <= most * 2 && bored < most; step++) {
      BlockRef block = player.world().blockAt(start.add(heading.multiply(step * 0.5D)));
      if (!SOFT.contains(block.type())) {
        continue;
      }
      if (getActiveBlockBreakLevel(player, block.location()) <= 0) {
        break;
      }
      for (ItemRef drop : block.drops(tool, player)) {
        for (ItemRef left : player.inventory().addItem(drop)) {
          player.world().dropItem(player.location().position(), left);
        }
      }
      fx(block.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .particle(Particles.BUBBLE, 6, 0D, 0D, 0D, 0.4D, 0.05D);
      block.setType(AIR, true);
      bored++;
    }
    if (bored == 0) {
      return Outcome.MISSED;
    }
    fx(start, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_SAND_BREAK, 1F, 0.8F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Hydro Jet aimed into sand, gravel, clay or mud bores straight through, and the dug blocks land in your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one jet bores at levels 1, 2 and 3.", impact = "Higher values bore longer tunnels.")
    int[] blocksByLevel = {2, 4, 6};
    @ConfigDoc(value = "Distance ahead of you checked for soft ground, in blocks.", impact = "Higher values start boring from farther.")
    double reach = 1.2D;
    @ConfigDoc(value = "Ticks after the jet that soft ground can still be reached.", impact = "Higher values cover longer jets.")
    int watchTicks = 10;
  }
}
